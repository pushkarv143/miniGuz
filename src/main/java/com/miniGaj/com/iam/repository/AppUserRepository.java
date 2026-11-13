package com.miniGaj.com.iam.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.enums.UserType;

public interface AppUserRepository extends JpaRepository<AppUser, Long>, JpaSpecificationExecutor<AppUser> {

	Optional<AppUser> findByEmailIgnoreCase(String email);

	boolean existsByEmailIgnoreCase(String email);

	/** The live account that proved this phone (at most one, enforced by uk_users_verified_phone). */
	Optional<AppUser> findByPhoneAndPhoneVerifiedAtIsNotNullAndDeletedAtIsNull(String phone);

	/** Live accounts that list this phone without having proven it. */
	List<AppUser> findByPhoneAndPhoneVerifiedAtIsNullAndDeletedAtIsNull(String phone);

	boolean existsByPhoneAndUserTypeAndDeletedAtIsNull(String phone, UserType userType);
}
