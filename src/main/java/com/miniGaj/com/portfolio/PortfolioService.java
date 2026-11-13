package com.miniGaj.com.portfolio;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.booking.api.BookingApi;
import com.miniGaj.com.booking.api.BookingApi.OwnedUnit;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.security.AuthorizationService;
import com.miniGaj.com.iam.security.CurrentUser;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.iam.security.ResourceRef;
import com.miniGaj.com.notification.NotificationService;
import com.miniGaj.com.property.api.PropertyApi;
import com.miniGaj.com.property.api.PropertyApi.PlotSnapshot;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;

/**
 * What a customer owns and what it is worth now (the original PropertyPortfolio:
 * purchase price, current market value, resale). A unit's value is its share of
 * the plot's latest valuation, by area; without a valuation it is the price paid.
 */
@Service
@RequiredArgsConstructor
public class PortfolioService {

	private final BookingApi bookingApi;
	private final PropertyApi propertyApi;
	private final PlotValuationRepository valuationRepository;
	private final ResaleRequestRepository resaleRepository;
	private final AuthorizationService authorizationService;
	private final NotificationService notifications;
	private final Clock clock;

	public record ValuationRequest(@NotNull UUID plotId, @NotNull @Positive @Digits(integer = 17, fraction = 2) BigDecimal value,
			@NotNull @PastOrPresent LocalDate valuedOn,
			@NotNull @Pattern(regexp = "MANUAL|GOVERNMENT_RATE|MARKET_SURVEY") String source,
			@Size(max = 500) String note) {
	}

	public record ResaleRequestBody(@NotNull @Positive @Digits(integer = 17, fraction = 2) BigDecimal askingPrice,
			@Size(max = 1000) String note) {
	}

	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record Holding(UUID bookingId, String bookingNo, String plotCode, String title, String unitLabel,
			String village, String district, String state, BigDecimal areaSqM, BigDecimal purchasePrice,
			Instant purchasedAt, String registryNumber, BigDecimal currentValue, LocalDate valuedOn,
			BigDecimal gain, BigDecimal gainPercent, String resaleStatus) {
	}

	public record Portfolio(int holdings, BigDecimal invested, BigDecimal currentValue, BigDecimal gain,
			BigDecimal gainPercent, List<Holding> items) {
	}

	/** A resale request; {@code bookingId} is internal, the booking APIs take {@code bookingUuid}. */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record ResaleView(Long id, Long bookingId, UUID bookingUuid, String bookingNo, Long customerUserId,
			BigDecimal askingPrice, String note, ResaleRequest.Status status, Instant createdAt, Instant updatedAt) {
	}

	@Transactional(readOnly = true)
	public Portfolio mine(Long userId) {
		List<ResaleRequest> resales = resaleRepository.findByCustomerUserIdOrderByCreatedAtDesc(userId);
		List<Holding> items = bookingApi.ownedBy(userId).stream().map(owned -> holding(owned, resales)).toList();
		BigDecimal invested = items.stream().map(Holding::purchasePrice).reduce(BigDecimal.ZERO, BigDecimal::add);
		BigDecimal value = items.stream().map(Holding::currentValue).reduce(BigDecimal.ZERO, BigDecimal::add);
		BigDecimal gain = value.subtract(invested);
		return new Portfolio(items.size(), invested, value, gain, percent(gain, invested), items);
	}

	private Holding holding(OwnedUnit owned, List<ResaleRequest> resales) {
		PlotSnapshot plot = propertyApi.get(owned.plotId());
		PlotValuation latest = valuationRepository.findFirstByPlotIdOrderByValuedOnDescIdDesc(owned.plotId()).orElse(null);
		BigDecimal value = latest == null ? owned.purchasePrice()
				: latest.getValue().multiply(owned.unitAreaSqM()).divide(plot.areaSqM(), 2, RoundingMode.HALF_UP);
		BigDecimal gain = value.subtract(owned.purchasePrice());
		String resale = resales.stream().filter(r -> r.getBookingId().equals(owned.bookingId())).findFirst()
				.map(r -> r.getStatus().name()).orElse(null);
		return new Holding(owned.bookingUuid(), owned.bookingNo(), plot.plotCode(), owned.listingTitle(), owned.unitLabel(),
				plot.village(), plot.district(), plot.state(), owned.unitAreaSqM(), owned.purchasePrice(),
				owned.registeredAt(), owned.registryNumber(), value, latest == null ? null : latest.getValuedOn(), gain,
				percent(gain, owned.purchasePrice()), resale);
	}

	/** Staff record a plot's current value (PORTFOLIO_VALUE reaching the plot's team / branch). */
	@Transactional
	public PlotValuation recordValuation(ValuationRequest request) {
		PlotSnapshot plot = propertyApi.getByUuid(request.plotId());
		ResourceRef ref = new ResourceRef(plot.ownerUserId(), plot.teamId(), plot.branchId());
		authorizationService.requireScope(PermissionCodes.PORTFOLIO_VALUE, scope -> scope.covers(ref),
				"plot " + plot.plotCode());
		PlotValuation valuation = new PlotValuation();
		valuation.setPlotId(plot.id());
		valuation.setValue(request.value());
		valuation.setValuedOn(request.valuedOn());
		valuation.setSource(request.source());
		valuation.setNote(request.note());
		valuation.setValuedBy(CurrentUser.get().orElseThrow().userId());
		valuation.setCreatedAt(clock.instant());
		return valuationRepository.save(valuation);
	}

	@Transactional(readOnly = true)
	public List<PlotValuation> valuations(UUID plotId) {
		return valuationRepository.findByPlotIdOrderByValuedOnDescIdDesc(propertyApi.getByUuid(plotId).id());
	}

	/** The customer asks the sales team to resell a unit they own. */
	@Transactional
	public ResaleView requestResale(Long userId, UUID bookingId, ResaleRequestBody body) {
		OwnedUnit owned = bookingApi.ownedBy(userId).stream().filter(o -> o.bookingUuid().equals(bookingId)).findFirst()
				.orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "You do not own this unit"));
		ResaleRequest request = new ResaleRequest();
		request.setBookingId(owned.bookingId());
		request.setCustomerUserId(userId);
		request.setAskingPrice(body.askingPrice());
		request.setNote(body.note() == null || body.note().isBlank() ? null : body.note().trim());
		try {
			request = resaleRepository.saveAndFlush(request);
		} catch (org.springframework.dao.DataIntegrityViolationException e) {
			throw new ApiException(ErrorCode.CONFLICT, "A resale request for this unit is already open");
		}
		notifications.notifyUser(userId, "Resale request received",
				"We received your request to resell " + owned.listingTitle() + " (" + owned.unitLabel() + ") at Rs "
						+ body.askingPrice().toPlainString() + ". Our team will contact you.",
				null, "RESALE", request.getId());
		return new ResaleView(request.getId(), owned.bookingId(), owned.bookingUuid(), owned.bookingNo(), userId,
				request.getAskingPrice(), request.getNote(), request.getStatus(), request.getCreatedAt(),
				request.getUpdatedAt());
	}

	@Transactional(readOnly = true)
	public List<ResaleView> openResales() {
		return resaleRepository.findByStatusInOrderByCreatedAtAsc(
				List.of(ResaleRequest.Status.OPEN, ResaleRequest.Status.IN_PROGRESS)).stream().map(this::view).toList();
	}

	@Transactional
	public ResaleView updateResale(Long id, ResaleRequest.Status status) {
		ResaleRequest request = resaleRepository.findById(id)
				.orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Resale request not found"));
		request.setStatus(status);
		return view(request);
	}

	private ResaleView view(ResaleRequest r) {
		BookingApi.BookingSnapshot booking = bookingApi.get(r.getBookingId());
		return new ResaleView(r.getId(), r.getBookingId(), booking.uuid(), booking.bookingNo(), r.getCustomerUserId(),
				r.getAskingPrice(), r.getNote(), r.getStatus(), r.getCreatedAt(), r.getUpdatedAt());
	}

	private static BigDecimal percent(BigDecimal part, BigDecimal whole) {
		return whole.signum() == 0 ? BigDecimal.ZERO
				: part.multiply(BigDecimal.valueOf(100)).divide(whole, 2, RoundingMode.HALF_UP);
	}
}
