package com.miniGaj.com.listing.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.common.Enum.PlotType;
import com.miniGaj.com.files.FileService;
import com.miniGaj.com.iam.api.PageResponse;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.security.CurrentUser;
import com.miniGaj.com.listing.domain.Favorite;
import com.miniGaj.com.listing.domain.FavoriteRepository;
import com.miniGaj.com.listing.domain.Listing;
import com.miniGaj.com.listing.domain.ListingRepository;
import com.miniGaj.com.listing.web.ListingDtos.ListingView;
import com.miniGaj.com.property.api.PropertyApi;

import lombok.RequiredArgsConstructor;

/**
 * Public search over PUBLISHED listings: full-text (Postgres tsvector), filters and
 * radius search. Everything is a bound parameter; sort keys are whitelisted.
 * When listings x filters outgrow Postgres, this is the class to back with
 * OpenSearch (fed from outbox events) - callers would not change.
 */
@Service
@RequiredArgsConstructor
public class ListingSearchService {

	private final NamedParameterJdbcTemplate jdbc;
	private final ListingRepository listingRepository;
	private final FavoriteRepository favoriteRepository;
	private final ListingViews views;
	private final PropertyApi propertyApi;
	@Value("${spring.jpa.properties.hibernate.default_schema:}")
	private String schema;

	public record Criteria(String q, PlotType plotType, String state, String district, BigDecimal minPrice,
			BigDecimal maxPrice, BigDecimal minAreaSqM, BigDecimal maxAreaSqM, BigDecimal lat, BigDecimal lng,
			Double radiusKm, Listing.SaleMode saleMode, String sort) {
	}

	/** Whitelisted orderings, over the columns of the search subquery "s". */
	private static final Map<String, String> SORTS = Map.of(
			"newest", "s.published_at desc, s.id desc",
			"price_asc", "s.min_price asc, s.id",
			"price_desc", "s.min_price desc, s.id",
			"area_desc", "s.area_sq_m desc, s.id",
			"distance", "s.distance_km asc nulls last, s.id",
			"relevance", "s.rank desc, s.published_at desc, s.id");

	@Transactional(readOnly = true)
	public PageResponse<ListingView> search(Criteria c, int page, int size) {
		if (page < 0 || size < 1 || size > 50) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED, "page must be >= 0 and size 1-50");
		}
		boolean geo = c.lat() != null && c.lng() != null;
		if (geo && (c.radiusKm() == null || c.radiusKm() <= 0 || c.radiusKm() > 500)) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED, "radiusKm must be between 0 and 500 with lat / lng");
		}
		String sort = c.sort() == null ? (c.q() != null && !c.q().isBlank() ? "relevance" : geo ? "distance" : "newest")
				: c.sort();
		String order = SORTS.get(sort);
		if (order == null) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED, "sort must be one of " + SORTS.keySet());
		}
		String prefix = schema == null || schema.isBlank() ? "" : schema.trim() + ".";
		MapSqlParameterSource params = new MapSqlParameterSource();
		List<String> where = new ArrayList<>();
		where.add("l.status = 'PUBLISHED'");
		String rank = "0";
		if (c.q() != null && !c.q().isBlank()) {
			where.add("l.search_vector @@ websearch_to_tsquery('simple', :q)");
			rank = "ts_rank(l.search_vector, websearch_to_tsquery('simple', :q))";
			params.addValue("q", c.q().trim());
		}
		add(where, params, c.plotType() == null ? null : c.plotType().name(), "l.plot_type = :plotType", "plotType");
		add(where, params, lowerOrNull(c.state()), "lower(l.state) = :state", "state");
		add(where, params, lowerOrNull(c.district()), "lower(l.district) = :district", "district");
		add(where, params, c.saleMode() == null ? null : c.saleMode().name(), "l.sale_mode = :saleMode", "saleMode");
		add(where, params, c.minAreaSqM(), "l.area_sq_m >= :minArea", "minArea");
		add(where, params, c.maxAreaSqM(), "l.area_sq_m <= :maxArea", "maxArea");
		add(where, params, c.minPrice(), "p.min_price >= :minPrice", "minPrice");
		add(where, params, c.maxPrice(), "p.min_price <= :maxPrice", "maxPrice");
		String distance = "null::float8";
		if (geo) {
			// Bounding box first (index-friendly), then the exact great-circle distance.
			double latDelta = c.radiusKm() / 111.0;
			double lngDelta = c.radiusKm() / (111.0 * Math.max(0.01, Math.cos(Math.toRadians(c.lat().doubleValue()))));
			where.add("l.latitude between :latMin and :latMax and l.longitude between :lngMin and :lngMax");
			params.addValue("latMin", c.lat().doubleValue() - latDelta).addValue("latMax", c.lat().doubleValue() + latDelta)
					.addValue("lngMin", c.lng().doubleValue() - lngDelta).addValue("lngMax", c.lng().doubleValue() + lngDelta);
			distance = "6371 * acos(least(1, cos(radians(:lat)) * cos(radians(l.latitude::float8))"
					+ " * cos(radians(l.longitude::float8) - radians(:lng)) + sin(radians(:lat)) * sin(radians(l.latitude::float8))))";
			params.addValue("lat", c.lat().doubleValue()).addValue("lng", c.lng().doubleValue())
					.addValue("radius", c.radiusKm());
		}
		String from = " from " + prefix + "listings l join (select listing_id, min(price) as min_price, "
				+ "count(*) filter (where status = 'AVAILABLE') as available from " + prefix + "listing_units"
				+ " group by listing_id) p on p.listing_id = l.id where " + String.join(" and ", where);
		String inner = "select l.id, " + rank + " as rank, " + distance + " as distance_km, p.min_price, l.published_at,"
				+ " l.area_sq_m" + from;
		String body = " from (" + inner + ") s" + (geo ? " where s.distance_km <= :radius" : "");
		Long total = jdbc.queryForObject("select count(*)" + body, params, Long.class);
		params.addValue("limit", size).addValue("offset", (long) page * size);
		List<Map<String, Object>> rows = jdbc.queryForList(
				"select s.id, s.distance_km" + body + " order by " + order + " limit :limit offset :offset", params);

		List<Long> ids = rows.stream().map(r -> ((Number) r.get("id")).longValue()).toList();
		Map<Long, Double> distances = new HashMap<>();
		rows.forEach(r -> distances.put(((Number) r.get("id")).longValue(),
				r.get("distance_km") == null ? null : Math.round(((Number) r.get("distance_km")).doubleValue() * 10) / 10.0));
		Map<Long, Listing> byId = listingRepository.findAllById(ids).stream()
				.collect(Collectors.toMap(Listing::getId, Function.identity()));
		List<ListingView> content = ids.stream().map(byId::get).map(l -> views.publicView(l, distances.get(l.getId())))
				.toList();
		long totalElements = total == null ? 0 : total;
		return new PageResponse<>(content, page, size, totalElements, (int) Math.ceil(totalElements / (double) size));
	}

	/** One public listing (PUBLISHED, or SOLD_OUT for shared links); a signed-in customer also learns if they saved it. */
	@Transactional(readOnly = true)
	public ListingView get(UUID listingId) {
		Listing listing = loadPublic(listingId);
		ListingView view = views.publicView(listing, null);
		return CurrentUser.get().filter(u -> u.userType() == UserType.CUSTOMER)
				.map(u -> view.withFavorite(favoriteRepository.existsById(new Favorite.Key(u.userId(), listing.getId()))))
				.orElse(view);
	}

	/** A photo / video of a public listing. */
	@Transactional(readOnly = true)
	public FileService.OpenedFile media(UUID listingId, Long mediaId) {
		Listing listing = loadPublic(listingId);
		return propertyApi.openMedia(listing.getPlotId(), mediaId);
	}

	Listing loadPublic(UUID listingId) {
		return listingRepository.findByUuid(listingId)
				.filter(l -> l.getStatus() == Listing.Status.PUBLISHED || l.getStatus() == Listing.Status.SOLD_OUT)
				.orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Listing not found"));
	}

	private static void add(List<String> where, MapSqlParameterSource params, Object value, String clause, String name) {
		if (value != null) {
			where.add(clause);
			params.addValue(name, value);
		}
	}

	private static String lowerOrNull(String value) {
		return value == null || value.isBlank() ? null : value.trim().toLowerCase();
	}
}
