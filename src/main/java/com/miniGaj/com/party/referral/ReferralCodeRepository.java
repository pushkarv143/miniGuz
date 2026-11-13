package com.miniGaj.com.party.referral;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

public interface ReferralCodeRepository extends JpaRepository<ReferralCode, String> {

	Optional<ReferralCode> findByOwnerUserId(Long ownerUserId);

	/** Row-locked so concurrent sign-ups cannot exceed max_uses. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select c from ReferralCode c where c.code = :code")
	Optional<ReferralCode> findForUpdate(@Param("code") String code);
}
