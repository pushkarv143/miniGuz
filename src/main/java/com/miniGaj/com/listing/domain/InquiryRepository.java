package com.miniGaj.com.listing.domain;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface InquiryRepository extends JpaRepository<Inquiry, Long>, JpaSpecificationExecutor<Inquiry> {

	Page<Inquiry> findByCustomerUserIdOrderByCreatedAtDesc(Long customerUserId, Pageable pageable);

	List<Inquiry> findByListingIdAndAssignedToUserIdIsNull(Long listingId);
}
