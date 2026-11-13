package com.miniGaj.com.party.referral;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ReferralRepository extends JpaRepository<Referral, Long> {

	List<Referral> findByReferrerUserIdOrderByCreatedAtDesc(Long referrerUserId);

	Optional<Referral> findByReferredUserId(Long referredUserId);
}
