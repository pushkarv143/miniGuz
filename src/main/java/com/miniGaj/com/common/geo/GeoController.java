package com.miniGaj.com.common.geo;

import java.util.List;
import java.util.concurrent.TimeUnit;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.miniGaj.com.common.geo.IndiaLocations.PincodeDetails;
import com.miniGaj.com.iam.api.ApiResponse;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.security.PublicReadPaths;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/** Indian states, districts and PIN codes for address forms. Public open data (India Post). */
@RestController
@RequestMapping("/api/v1/geo")
@RequiredArgsConstructor
@Tag(name = "Locations", description = "Indian states, districts and PIN codes (India Post directory)")
public class GeoController {

	static final List<String> PUBLIC_GET_PATHS = List.of("/api/v1/geo/states", "/api/v1/geo/districts",
			"/api/v1/geo/pincodes/*");

	/** The directory changes a few times a year; browsers may keep answers for a day. */
	private static final CacheControl CACHE = CacheControl.maxAge(1, TimeUnit.DAYS).cachePublic();

	private final IndiaLocations locations;

	@Operation(summary = "States and union territories")
	@PreAuthorize("permitAll()")
	@GetMapping("/states")
	public ResponseEntity<ApiResponse<List<String>>> states() {
		return ResponseEntity.ok().cacheControl(CACHE).body(ApiResponse.ok(locations.states()));
	}

	@Operation(summary = "Districts of a state")
	@PreAuthorize("permitAll()")
	@GetMapping("/districts")
	public ResponseEntity<ApiResponse<List<String>>> districts(@RequestParam String state) {
		return ResponseEntity.ok().cacheControl(CACHE).body(ApiResponse.ok(locations.districts(state)));
	}

	@Operation(summary = "Look up a PIN code", description = "State, district and the post offices (localities) it serves.")
	@PreAuthorize("permitAll()")
	@GetMapping("/pincodes/{pincode}")
	public ResponseEntity<ApiResponse<PincodeDetails>> pincode(@PathVariable String pincode) {
		PincodeDetails details = locations.pincode(pincode)
				.orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "PIN code " + pincode + " does not exist"));
		return ResponseEntity.ok().cacheControl(CACHE).body(ApiResponse.ok(details));
	}

	@Component
	static class GeoPublicPaths implements PublicReadPaths {

		@Override
		public List<String> paths() {
			return PUBLIC_GET_PATHS;
		}
	}
}
