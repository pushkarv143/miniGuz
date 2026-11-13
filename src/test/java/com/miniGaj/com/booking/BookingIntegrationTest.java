package com.miniGaj.com.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jayway.jsonpath.JsonPath;
import com.miniGaj.com.booking.api.BookingApi;
import com.miniGaj.com.booking.service.BookingService;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.support.BusinessIntegrationTest;

/** Phase 16: reservations, races, expiry, cancellation, registry. Payments are simulated via BookingApi. */
class BookingIntegrationTest extends BusinessIntegrationTest {

	@Autowired private BookingService bookingService;
	@Autowired private BookingApi bookingApi;
	@Autowired private PlatformTransactionManager transactionManager;

	private String admin;
	private String seller;
	private String buyer;
	private String buyer2;
	private String listing;

	@BeforeEach
	void marketplace() throws Exception {
		createBackOfficeUser("admin@company.com", "ADMIN", false);
		admin = accessToken(backOfficeLogin("admin@company.com", PASSWORD));
		registerVerified("seller@example.com", PASSWORD);
		seller = accessToken(customerLogin("seller@example.com", PASSWORD));
		registerVerified("buyer@example.com", PASSWORD);
		buyer = accessToken(customerLogin("buyer@example.com", PASSWORD));
		registerVerified("buyer2@example.com", PASSWORD);
		buyer2 = accessToken(customerLogin("buyer2@example.com", PASSWORD));
		listing = publishedListing(admin, verifiedPlot(seller, null, admin, "Sanganer"), 1000000, 1200000);
	}

	@Test
	void aBuyerReservesPaysAndTheSaleIsRegistered() throws Exception {
		String booked = book(buyer, unitId(listing, 0)).andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.status").value("HELD"))
				.andExpect(jsonPath("$.data.tokenAmount").value(100000))
				.andExpect(jsonPath("$.data.holdExpiresAt").exists())
				.andExpect(jsonPath("$.data.location").doesNotExist())
				.andReturn().getResponse().getContentAsString();
		String booking = JsonPath.read(booked, "$.data.id");
		mvc.perform(get("/api/v1/listings/{id}", listing)).andExpect(jsonPath("$.data.units[0].status").value("HELD"));

		// Less than the token is refused; the token confirms; the rest completes.
		assertThatThrownBy(() -> pay(booking, 5000)).isInstanceOf(ApiException.class).hasMessageContaining("token");
		pay(booking, 100000);
		authed(get("/api/v1/bookings/{id}", booking), buyer)
				.andExpect(jsonPath("$.data.status").value("BOOKED"))
				.andExpect(jsonPath("$.data.balanceDue").value(900000))
				.andExpect(jsonPath("$.data.location.latitude").value(26.8205)); // exact once booked
		pay(booking, 900000);
		authed(get("/api/v1/bookings/{id}", booking), buyer).andExpect(jsonPath("$.data.status").value("PAID"));

		postJsonAuthed(buyer, "/api/v1/bookings/{id}/registry", Map.of("registryNumber", "R-1", "registryDate",
				LocalDate.now().toString()), booking).andExpect(status().isForbidden());
		postJsonAuthed(admin, "/api/v1/bookings/{id}/registry", Map.of("registryNumber", "REG/2026/0042",
				"registryDate", LocalDate.now().toString()), booking)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("REGISTERED"))
				.andExpect(jsonPath("$.data.events.length()").value(4));
		mvc.perform(get("/api/v1/listings/{id}", listing)).andExpect(jsonPath("$.data.units[0].status").value("SOLD"));
	}

	@Test
	void twoBuyersRacingForOneUnitGetOneReservation() throws Exception {
		long unit = unitId(listing, 0);
		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			Callable<Integer> first = () -> book(buyer, unit).andReturn().getResponse().getStatus();
			Callable<Integer> second = () -> book(buyer2, unit).andReturn().getResponse().getStatus();
			Future<Integer> a = pool.submit(first);
			Future<Integer> b = pool.submit(second);
			assertThat(java.util.List.of(a.get(), b.get())).containsExactlyInAnyOrder(201, 409);
		} finally {
			pool.shutdown();
		}
		assertThat(countRows("bookings where status = 'HELD'")).isEqualTo(1);
	}

	@Test
	void unpaidReservationsExpireAndFreeTheUnit() throws Exception {
		String booking = JsonPath.read(book(buyer, unitId(listing, 0)).andReturn().getResponse().getContentAsString(),
				"$.data.id");
		jdbc.update("update mg_spe_test.bookings set hold_expires_at = now() - interval '1 minute'");
		assertThatThrownBy(() -> pay(booking, 100000)).isInstanceOf(ApiException.class).hasMessageContaining("expired");

		Integer expired = new TransactionTemplate(transactionManager).execute(s -> bookingService.expireDue());
		assertThat(expired).isEqualTo(1);
		authed(get("/api/v1/bookings/{id}", booking), buyer).andExpect(jsonPath("$.data.status").value("EXPIRED"));
		book(buyer2, unitId(listing, 0)).andExpect(status().isCreated());
	}

	@Test
	void cancellingAPaidBookingReleasesTheUnitAndAsksForARefund() throws Exception {
		String booking = JsonPath.read(book(buyer, unitId(listing, 1)).andReturn().getResponse().getContentAsString(),
				"$.data.id");
		pay(booking, 120000);
		postJsonAuthed(buyer2, "/api/v1/bookings/{id}/cancel", Map.of("reason", "not mine"), booking)
				.andExpect(status().isForbidden());
		postJsonAuthed(buyer, "/api/v1/bookings/{id}/cancel", Map.of("reason", "Changed my mind"), booking)
				.andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("CANCELLED"));
		mvc.perform(get("/api/v1/listings/{id}", listing)).andExpect(jsonPath("$.data.units[1].status").value("AVAILABLE"));
		assertThat(countRows("outbox_events where event_type = 'BOOKING_CANCELLED_WITH_PAYMENTS'")).isEqualTo(1);
	}

	@Test
	void bookingRulesAreEnforced() throws Exception {
		book(seller, unitId(listing, 0)).andExpect(status().isConflict()); // own plot
		book(admin, unitId(listing, 0)).andExpect(status().isBadRequest()); // employees book only for a customer
		postJsonAuthed(buyer, "/api/v1/bookings", Map.of("listingId", listing, "unitId", unitId(listing, 0),
				"agentCode", "AG999999")).andExpect(status().isBadRequest());

		book(buyer, unitId(listing, 0)).andExpect(status().isCreated());
		authed(get("/api/v1/bookings"), buyer).andExpect(jsonPath("$.data.content.length()").value(1));
		authed(get("/api/v1/bookings"), buyer2).andExpect(jsonPath("$.data.content.length()").value(0));
		authed(get("/api/v1/bookings"), admin).andExpect(jsonPath("$.data.content.length()").value(1));
	}

	@Test
	void customersWhoNeverAcceptedTheTermsAcceptBeforeBookingOnline() throws Exception {
		// Like a customer onboarded at the office: no Terms / Privacy decision on record.
		jdbc.update("delete from mg_spe_test.consents where user_id = ?", userIdOf("buyer2@example.com"));

		book(buyer2, unitId(listing, 0)).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.error.code").value("TERMS_NOT_ACCEPTED"));
		assertThat(countRows("bookings")).isZero();

		postJsonAuthed(buyer2, "/api/v1/me/consents", Map.of("type", "TERMS", "granted", true)).andExpect(status().isOk());
		postJsonAuthed(buyer2, "/api/v1/me/consents", Map.of("type", "PRIVACY", "granted", true)).andExpect(status().isOk());
		book(buyer2, unitId(listing, 0)).andExpect(status().isCreated());
	}

	private org.springframework.test.web.servlet.ResultActions book(String token, long unitId) throws Exception {
		return postJsonAuthed(token, "/api/v1/bookings", Map.of("listingId", listing, "unitId", unitId));
	}

	private void pay(String booking, long amount) {
		new TransactionTemplate(transactionManager).executeWithoutResult(s -> {
			Long id = jdbc.queryForObject("select id from mg_spe_test.bookings where uuid = ?::uuid", Long.class, booking);
			bookingApi.applyPayment(id, BigDecimal.valueOf(amount), 0L);
		});
	}

	@SuppressWarnings("unused")
	private static UUID uuid(String value) {
		return UUID.fromString(value);
	}
}
