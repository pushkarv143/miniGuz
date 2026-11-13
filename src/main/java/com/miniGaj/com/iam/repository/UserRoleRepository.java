package com.miniGaj.com.iam.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.miniGaj.com.iam.entity.UserRole;

public interface UserRoleRepository extends JpaRepository<UserRole, Long> {

	@Query("select ur from UserRole ur join fetch ur.role where ur.user.id = :userId")
	List<UserRole> findByUserIdWithRole(@Param("userId") Long userId);

	@Query("select ur from UserRole ur join fetch ur.role where ur.user.id in :userIds")
	List<UserRole> findByUserIdsWithRole(@Param("userIds") Collection<Long> userIds);

	/** True when at least one non-deleted user holds the named role. */
	@Query("""
			select count(ur) > 0 from UserRole ur
			where ur.role.name = :roleName
			  and ur.user.status <> com.miniGaj.com.iam.enums.UserStatus.DELETED
			""")
	boolean existsActiveHolderOfRole(@Param("roleName") String roleName);

	/** ACTIVE users holding the role - used to protect the last holder of a privileged role. */
	@Query("""
			select count(ur) from UserRole ur
			where ur.role.id = :roleId
			  and ur.user.status = com.miniGaj.com.iam.enums.UserStatus.ACTIVE
			""")
	long countActiveHolders(@Param("roleId") Long roleId);

	long countByRole_Id(Long roleId);

	/** Active employees whose roles grant the permission (candidates; user DENY is resolved per user). */
	@Query("""
			select distinct ur.user.id from UserRole ur, RolePermission rp
			where rp.role = ur.role
			  and rp.permission.code = :code
			  and ur.user.status = com.miniGaj.com.iam.enums.UserStatus.ACTIVE
			  and ur.user.userType = com.miniGaj.com.iam.enums.UserType.BACK_OFFICE
			""")
	List<Long> findActiveStaffGranted(@Param("code") String permissionCode);
}
