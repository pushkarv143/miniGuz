package com.miniGaj.com.iam.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.miniGaj.com.iam.entity.UserPermission;

public interface UserPermissionRepository extends JpaRepository<UserPermission, Long> {

	@Query("select up from UserPermission up join fetch up.permission where up.user.id = :userId")
	List<UserPermission> findByUserIdWithPermission(@Param("userId") Long userId);

	/** Active employees with a user-level ALLOW of the permission (candidates; DENY is resolved per user). */
	@Query("""
			select distinct up.user.id from UserPermission up
			where up.permission.code = :code
			  and up.effect = com.miniGaj.com.iam.enums.PermissionEffect.ALLOW
			  and up.user.status = com.miniGaj.com.iam.enums.UserStatus.ACTIVE
			  and up.user.userType = com.miniGaj.com.iam.enums.UserType.BACK_OFFICE
			""")
	List<Long> findActiveStaffAllowed(@Param("code") String permissionCode);
}
