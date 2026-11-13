package com.miniGaj.com.booking.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

public interface BookingRepository extends JpaRepository<Booking, Long>, JpaSpecificationExecutor<Booking> {

	Optional<Booking> findByUuid(UUID uuid);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select b from Booking b where b.uuid = :uuid")
	Optional<Booking> findByUuidForUpdate(@Param("uuid") UUID uuid);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select b from Booking b where b.id = :id")
	Optional<Booking> findByIdForUpdate(@Param("id") Long id);

	/** Ids only: each expiry then locks and re-checks its booking. */
	@Query("select b.id from Booking b where b.status = 'HELD' and b.holdExpiresAt < :now order by b.holdExpiresAt")
	List<Long> findExpiredHoldIds(@Param("now") Instant now);

	long countByBuyerUserIdAndStatus(Long buyerUserId, Booking.Status status);

	List<Booking> findByBuyerUserIdAndStatusIn(Long buyerUserId, List<Booking.Status> statuses);
}
