package com.miniGaj.com.listing.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

public interface ListingUnitRepository extends JpaRepository<ListingUnit, Long> {

	List<ListingUnit> findByListingIdOrderByUnitNoAsc(Long listingId);

	Optional<ListingUnit> findByIdAndListingId(Long id, Long listingId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select u from ListingUnit u where u.id = :id")
	Optional<ListingUnit> findByIdForUpdate(@Param("id") Long id);

	/** Holds that ran out (the buyer never paid the token). */
	List<ListingUnit> findByStatusAndHeldUntilBefore(ListingUnit.Status status, Instant now);

	long countByListingIdAndStatusNot(Long listingId, ListingUnit.Status status);

	long countByListingIdAndStatusIn(Long listingId, List<ListingUnit.Status> statuses);
}
