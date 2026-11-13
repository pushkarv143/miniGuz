package com.miniGaj.com.portfolio;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ResaleRequestRepository extends JpaRepository<ResaleRequest, Long> {

	List<ResaleRequest> findByStatusInOrderByCreatedAtAsc(List<ResaleRequest.Status> statuses);

	List<ResaleRequest> findByCustomerUserIdOrderByCreatedAtDesc(Long customerUserId);
}
