package com.miniGaj.com.iam.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.NoRepositoryBean;

import com.miniGaj.com.iam.entity.OneTimeToken;

import jakarta.persistence.LockModeType;

/** Shared queries for the single-use token tables. */
@NoRepositoryBean
public interface OneTimeTokenRepository<T extends OneTimeToken> extends JpaRepository<T, Long> {

	/** Row-locked so a token cannot be consumed twice by concurrent requests. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<T> findByTokenHash(String tokenHash);

	List<T> findByUser_IdAndUsedAtIsNull(Long userId);
}
