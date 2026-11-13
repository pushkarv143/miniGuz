package com.miniGaj.com.iam.repository;

import java.util.List;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

import com.miniGaj.com.iam.entity.PasswordHistory;

public interface PasswordHistoryRepository extends JpaRepository<PasswordHistory, Long> {

	List<PasswordHistory> findByUser_IdOrderByCreatedAtDesc(Long userId, Limit limit);
}
