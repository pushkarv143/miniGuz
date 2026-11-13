package com.miniGaj.com.booking.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** Frees units whose buyer did not pay the token in time. */
@Slf4j
@Component
@RequiredArgsConstructor
public class BookingExpiryJob {

	private final BookingService bookingService;
	@Value("${booking.expiry-job.enabled:true}")
	private boolean enabled;

	@Scheduled(fixedDelayString = "${booking.expiry-job.interval:60s}")
	public void run() {
		if (!enabled) {
			return;
		}
		int expired = bookingService.expireDue();
		if (expired > 0) {
			log.info("Released {} unpaid reservation(s)", expired);
		}
	}
}
