package com.miniGaj.com.iam.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.miniGaj.com.iam.entity.Branch;

public interface BranchRepository extends JpaRepository<Branch, Long> {

	boolean existsByCodeIgnoreCase(String code);

	Optional<Branch> findByCodeIgnoreCase(String code);

	List<Branch> findAllByOrderByNameAsc();
}
