package com.miniGaj.com.property.domain;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

public interface PlotRepository extends JpaRepository<Plot, Long>, JpaSpecificationExecutor<Plot> {

	Optional<Plot> findByUuid(UUID uuid);

	/** Row-locked for status changes (submit / approve / reject / list / sell). */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select p from Plot p where p.uuid = :uuid")
	Optional<Plot> findByUuidForUpdate(@Param("uuid") UUID uuid);
}
