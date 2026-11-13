package com.miniGaj.com.iam.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.miniGaj.com.iam.entity.Permission;

public interface PermissionRepository extends JpaRepository<Permission, Long> {

	Optional<Permission> findByCode(String code);

	boolean existsByCode(String code);

	List<Permission> findAllByOrderByModuleAscCodeAsc();
}
