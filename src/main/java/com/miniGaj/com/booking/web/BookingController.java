package com.miniGaj.com.booking.web;

import java.util.Map;
import java.util.UUID;

import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.miniGaj.com.booking.domain.Booking;
import com.miniGaj.com.booking.service.BookingService;
import com.miniGaj.com.booking.web.BookingDtos.BookRequest;
import com.miniGaj.com.booking.web.BookingDtos.BookingView;
import com.miniGaj.com.booking.web.BookingDtos.CancelRequest;
import com.miniGaj.com.booking.web.BookingDtos.RegistryRequest;
import com.miniGaj.com.iam.api.ApiResponse;
import com.miniGaj.com.iam.api.PageRequests;
import com.miniGaj.com.iam.api.PageResponse;
import com.miniGaj.com.iam.security.AuthenticatedUser;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.iam.security.RequirePermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1/bookings")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Bookings", description = "Reserve a unit, pay the token, complete the sale")
public class BookingController {

	private final BookingService bookingService;

	@Operation(summary = "Book a unit", description = "Reserves the unit (HELD) for 15 minutes; pay the token via "
			+ "POST /api/v1/bookings/{id}/payments (online) or /payments/counter (at the office) to confirm it. "
			+ "Staff book for a customer by sending customerUserId; the booking must fall within their BOOKING_CREATE scope.")
	@RequirePermission(PermissionCodes.BOOKING_CREATE)
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<BookingView> book(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@Valid @RequestBody BookRequest request) {
		return ApiResponse.ok("Unit reserved", bookingService.book(caller, request.listingId(), request.unitId(),
				request.agentCode(), request.customerUserId()));
	}

	@Operation(summary = "List bookings", description = "Customers: their own; agents: attributed to them; managers: "
			+ "their team / branch.")
	@RequirePermission(PermissionCodes.BOOKING_VIEW)
	@GetMapping
	public ApiResponse<PageResponse<BookingView>> list(@RequestParam(required = false) Booking.Status status,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return ApiResponse.ok(bookingService.list(status,
				PageRequests.of(page, size, null, Map.of(), Sort.by(Sort.Direction.DESC, "createdAt"))));
	}

	@Operation(summary = "Get a booking", description = "History, and the exact plot location once the token is paid.")
	@RequirePermission(PermissionCodes.BOOKING_VIEW)
	@GetMapping("/{bookingId}")
	public ApiResponse<BookingView> get(@PathVariable UUID bookingId) {
		return ApiResponse.ok(bookingService.get(bookingId));
	}

	@Operation(summary = "Cancel a booking", description = "Money already paid becomes a refund request that finance "
			+ "approves (GET /api/v1/refunds/pending).")
	@RequirePermission(PermissionCodes.BOOKING_CANCEL)
	@PostMapping("/{bookingId}/cancel")
	public ApiResponse<BookingView> cancel(@PathVariable UUID bookingId, @Valid @RequestBody CancelRequest request) {
		return ApiResponse.ok("Booking cancelled", bookingService.cancel(bookingId, request.reason()));
	}

	@Operation(summary = "Record the registry", description = "Staff: PAID -> REGISTERED; the unit is sold.")
	@RequirePermission(PermissionCodes.BOOKING_UPDATE)
	@PostMapping("/{bookingId}/registry")
	public ApiResponse<BookingView> register(@PathVariable UUID bookingId, @Valid @RequestBody RegistryRequest request) {
		return ApiResponse.ok("Registry recorded",
				bookingService.register(bookingId, request.registryNumber(), request.registryDate()));
	}
}
