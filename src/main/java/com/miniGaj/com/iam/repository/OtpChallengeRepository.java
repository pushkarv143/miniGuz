package com.miniGaj.com.iam.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.miniGaj.com.iam.entity.OtpChallenge;

import jakarta.persistence.LockModeType;

public interface OtpChallengeRepository extends JpaRepository<OtpChallenge, UUID> {

	/** Row-locked so concurrent guesses are counted one by one. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select c from OtpChallenge c where c.id = :id")
	Optional<OtpChallenge> findForUpdate(@Param("id") UUID id);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select c from OtpChallenge c where c.signupTokenHash = :hash")
	Optional<OtpChallenge> findBySignupTokenForUpdate(@Param("hash") String signupTokenHash);

	List<OtpChallenge> findByPhoneAndPurposeAndConsumedAtIsNull(String phone, OtpChallenge.Purpose purpose);
}
