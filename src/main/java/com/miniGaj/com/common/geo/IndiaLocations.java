package com.miniGaj.com.common.geo;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Indian states, districts and PIN codes from the India Post directory
 * ({@code india_post_offices}). Address and plot forms read it to fill the
 * location from a PIN; {@link #check} is the server-side rule behind them.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IndiaLocations {

	public static final String INDIA = "IN";
	private static final String PIN_PATTERN = "^[1-9][0-9]{5}$";

	/** Old or informal names people still type, mapped to the directory's name. */
	private static final Map<String, String> ALIASES = Map.ofEntries(
			Map.entry("orissa", "Odisha"),
			Map.entry("pondicherry", "Puducherry"),
			Map.entry("uttaranchal", "Uttarakhand"),
			Map.entry("newdelhi", "Delhi"),
			Map.entry("nctofdelhi", "Delhi"),
			Map.entry("nationalcapitalterritoryofdelhi", "Delhi"),
			Map.entry("damananddiu", "Dadra and Nagar Haveli and Daman and Diu"),
			Map.entry("dadraandnagarhaveli", "Dadra and Nagar Haveli and Daman and Diu"),
			Map.entry("andamanandnicobar", "Andaman and Nicobar Islands"),
			Map.entry("jk", "Jammu and Kashmir"));

	private final JdbcTemplate jdbc;

	private volatile List<String> states;
	private final Map<String, List<String>> districts = new ConcurrentHashMap<>();

	public record PostOffice(String name, String officeType, boolean delivery, String district, String state,
			BigDecimal latitude, BigDecimal longitude) {
	}

	/** Everything known about one PIN. Most PINs sit in one district; a few cross a district or state line. */
	public record PincodeDetails(String pincode, String state, String district, List<String> states,
			List<String> districts, List<PostOffice> offices) {
	}

	/** A location as it should be stored: names spelled as in the directory. */
	public record Location(String state, String district, String postalCode) {
	}

	public List<String> states() {
		List<String> cached = states;
		if (cached == null) {
			cached = jdbc.queryForList("SELECT DISTINCT state FROM india_post_offices ORDER BY state", String.class);
			states = cached;
		}
		return cached;
	}

	/** Districts of a state; the state may be given in any common spelling. */
	public List<String> districts(String state) {
		String canonical = canonicalState(state).orElse(null);
		if (canonical == null) {
			return List.of();
		}
		return districts.computeIfAbsent(canonical, s -> jdbc.queryForList(
				"SELECT DISTINCT district FROM india_post_offices WHERE state = ? ORDER BY district", String.class, s));
	}

	public Optional<PincodeDetails> pincode(String pincode) {
		String pin = pincode == null ? "" : pincode.trim();
		if (!pin.matches(PIN_PATTERN)) {
			return Optional.empty();
		}
		List<PostOffice> offices = jdbc.query("""
				SELECT office_name, office_type, delivery, district, state, latitude, longitude
				FROM india_post_offices WHERE pincode = ?
				ORDER BY CASE office_type WHEN 'HO' THEN 0 WHEN 'PO' THEN 1 ELSE 2 END, office_name""",
				(rs, n) -> new PostOffice(rs.getString(1), rs.getString(2), rs.getBoolean(3), rs.getString(4),
						rs.getString(5), rs.getBigDecimal(6), rs.getBigDecimal(7)), pin);
		if (offices.isEmpty()) {
			return Optional.empty();
		}
		List<String> pinStates = mostCommonFirst(offices, PostOffice::state);
		List<String> pinDistricts = mostCommonFirst(offices, PostOffice::district);
		return Optional.of(new PincodeDetails(pin, pinStates.get(0), pinDistricts.get(0), pinStates, pinDistricts, offices));
	}

	/**
	 * Validates an Indian location and returns it spelled as in the directory. Refuses a
	 * state that is not an Indian state or union territory, a PIN that does not exist and
	 * a PIN outside the state. A district the directory does not list is kept as typed:
	 * new districts appear before the directory catches up.
	 */
	public Location check(String country, String state, String district, String postalCode) {
		String typedState = trimToNull(state);
		String typedDistrict = trimToNull(district);
		String pin = trimToNull(postalCode);
		if (country != null && !INDIA.equals(country)) {
			return new Location(typedState, typedDistrict, pin);
		}
		if (states().isEmpty()) {
			log.warn("India Post directory is not loaded; location not checked");
			return new Location(typedState, typedDistrict, pin);
		}

		List<Map<String, String>> errors = new ArrayList<>();
		String canonical = typedState == null ? null : canonicalState(typedState).orElse(null);
		if (typedState != null && canonical == null) {
			errors.add(error("state", "is not a state or union territory of India"));
		}
		if (pin != null) {
			if (!pin.matches(PIN_PATTERN)) {
				errors.add(error("postalCode", "must be a 6-digit Indian PIN code"));
			} else {
				Optional<PincodeDetails> details = pincode(pin);
				if (details.isEmpty()) {
					errors.add(error("postalCode", "PIN code " + pin + " does not exist"));
				} else if (canonical != null && !details.get().states().contains(canonical)) {
					errors.add(error("postalCode", "PIN code " + pin + " is in " + details.get().state() + ", not " + canonical));
				}
			}
		}
		if (!errors.isEmpty()) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED, "Check the address: " + errors.get(0).get("message"), errors);
		}

		String canonicalDistrict = typedDistrict;
		if (typedDistrict != null && canonical != null) {
			canonicalDistrict = districts(canonical).stream().filter(d -> key(d).equals(key(typedDistrict)))
					.findFirst().orElse(typedDistrict);
		}
		return new Location(canonical != null ? canonical : typedState, canonicalDistrict, pin);
	}

	public Optional<String> canonicalState(String state) {
		if (state == null || state.isBlank()) {
			return Optional.empty();
		}
		String key = key(state);
		String alias = ALIASES.get(key);
		if (alias != null) {
			return Optional.of(alias);
		}
		return states().stream().filter(s -> key(s).equals(key)).findFirst();
	}

	void evictCaches() {
		states = null;
		districts.clear();
	}

	/** Case, spaces, "&" vs "and", a leading "The" and punctuation do not matter. */
	private static String key(String name) {
		return name.toLowerCase(Locale.ROOT).replace("&", "and").replaceFirst("^\\s*the\\s+", "")
				.replaceAll("[^a-z]", "");
	}

	private static <T> List<String> mostCommonFirst(List<T> items, Function<T, String> field) {
		Map<String, Long> counts = items.stream()
				.collect(Collectors.groupingBy(field, LinkedHashMap::new, Collectors.counting()));
		return counts.entrySet().stream()
				.sorted(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder()))
				.map(Map.Entry::getKey).toList();
	}

	private static Map<String, String> error(String field, String message) {
		return Map.of("field", field, "message", message);
	}

	private static String trimToNull(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}
}
