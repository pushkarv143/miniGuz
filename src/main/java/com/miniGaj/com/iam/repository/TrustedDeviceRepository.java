package com.miniGaj.com.iam.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.miniGaj.com.iam.entity.TrustedDevice;

import jakarta.persistence.LockModeType;

public interface TrustedDeviceRepository extends JpaRepository<TrustedDevice, UUID> {

	/** Row-locked so parallel PIN guesses are all counted. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select d from TrustedDevice d join fetch d.user where d.id = :id")
	Optional<TrustedDevice> findForUpdate(@Param("id") UUID id);

	List<TrustedDevice> findByUser_IdAndRevokedAtIsNullOrderByCreatedAtDesc(Long userId);

	long countByUser_IdAndRevokedAtIsNull(Long userId);
}
