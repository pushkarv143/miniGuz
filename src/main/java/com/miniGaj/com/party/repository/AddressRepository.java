package com.miniGaj.com.party.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.miniGaj.com.party.entity.Address;

public interface AddressRepository extends JpaRepository<Address, Long> {

	/** Primary first, then oldest first. */
	List<Address> findByUserIdOrderByPrimaryDescCreatedAtAsc(Long userId);

	Optional<Address> findByIdAndUserId(Long id, Long userId);

	long countByUserId(Long userId);
}
