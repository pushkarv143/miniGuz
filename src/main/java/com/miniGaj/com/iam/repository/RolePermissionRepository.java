package com.miniGaj.com.iam.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.miniGaj.com.iam.entity.RolePermission;

public interface RolePermissionRepository extends JpaRepository<RolePermission, Long> {

	@Query("select rp from RolePermission rp join fetch rp.permission where rp.role.id in :roleIds")
	List<RolePermission> findByRoleIdsWithPermission(@Param("roleIds") Collection<Long> roleIds);
}
