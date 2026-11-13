package com.miniGaj.com.payment.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

public interface PaymentRepository extends JpaRepository<Payment, Long>, JpaSpecificationExecutor<Payment> {

	Optional<Payment> findByUuid(UUID uuid);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select p from Payment p where p.provider = :provider and p.providerOrderId = :orderId")
	Optional<Payment> findByOrderForUpdate(@Param("provider") String provider, @Param("orderId") String orderId);

	List<Payment> findByBookingIdOrderByCreatedAtAsc(Long bookingId);

	List<Payment> findByBookingIdAndStatus(Long bookingId, Payment.Status status);

	long countByPayerUserIdAndStatus(Long payerUserId, Payment.Status status);
}
