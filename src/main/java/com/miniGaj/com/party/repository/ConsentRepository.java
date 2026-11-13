package com.miniGaj.com.party.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.miniGaj.com.party.PartyEnums.ConsentType;
import com.miniGaj.com.party.entity.Consent;

public interface ConsentRepository extends JpaRepository<Consent, Long> {

	/** Current decision for one type. */
	Optional<Consent> findFirstByUserIdAndTypeOrderByCreatedAtDescIdDesc(Long userId, ConsentType type);

	/** Full history, newest first. */
	List<Consent> findByUserIdOrderByCreatedAtDescIdDesc(Long userId);
}
