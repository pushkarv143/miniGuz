package com.miniGaj.com.iam.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.miniGaj.com.iam.entity.Team;

public interface TeamRepository extends JpaRepository<Team, Long> {

	List<Team> findByBranch_IdOrderByNameAsc(Long branchId);

	boolean existsByBranch_IdAndNameIgnoreCase(Long branchId, String name);
}
