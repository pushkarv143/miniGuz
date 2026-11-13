package com.miniGaj.com.payment.domain;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

public interface CommissionRepository extends JpaRepository<Commission, Long>, JpaSpecificationExecutor<Commission> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select c from Commission c where c.id = :id")
	Optional<Commission> findByIdForUpdate(@Param("id") Long id);

	List<Commission> findByBookingId(Long bookingId);

	boolean existsByBookingId(Long bookingId);
}
