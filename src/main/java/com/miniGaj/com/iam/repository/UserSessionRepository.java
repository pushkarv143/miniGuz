package com.miniGaj.com.iam.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.miniGaj.com.iam.entity.UserSession;

import jakarta.persistence.LockModeType;

public interface UserSessionRepository extends JpaRepository<UserSession, UUID>, JpaSpecificationExecutor<UserSession> {

	/** Row-locked so two concurrent refreshes of the same token cannot both rotate it. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select s from UserSession s join fetch s.user where s.refreshTokenHash = :hash")
	Optional<UserSession> findForRefresh(@Param("hash") String refreshTokenHash);

	List<UserSession> findByUser_IdAndRevokedAtIsNullOrderByLastUsedAtDesc(Long userId);
}
