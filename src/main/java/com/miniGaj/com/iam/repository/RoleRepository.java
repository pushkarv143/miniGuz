package com.miniGaj.com.iam.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.miniGaj.com.iam.entity.Role;

public interface RoleRepository extends JpaRepository<Role, Long> {

	Optional<Role> findByName(String name);

	boolean existsByNameIgnoreCase(String name);

	List<Role> findAllByOrderByNameAsc();

	List<Role> findByPrivilegedTrue();
}
