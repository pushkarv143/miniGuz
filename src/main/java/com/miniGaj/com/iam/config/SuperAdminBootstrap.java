package com.miniGaj.com.iam.config;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.entity.PasswordHistory;
import com.miniGaj.com.iam.entity.Role;
import com.miniGaj.com.iam.entity.UserRole;
import com.miniGaj.com.iam.enums.AuditAction;
import com.miniGaj.com.iam.enums.UserStatus;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.iam.repository.AppUserRepository;
import com.miniGaj.com.iam.repository.PasswordHistoryRepository;
import com.miniGaj.com.iam.repository.RoleRepository;
import com.miniGaj.com.iam.repository.UserRoleRepository;
import com.miniGaj.com.iam.security.PasswordPolicy;
import com.miniGaj.com.iam.security.SystemRoles;
import com.miniGaj.com.iam.service.AuditService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Creates the first SUPER_ADMIN from BOOTSTRAP_ADMIN_EMAIL / BOOTSTRAP_ADMIN_PASSWORD.
 * Runs only while no SUPER_ADMIN exists, so after the first start the variables are
 * inert; further admins are created through the admin API. Never promotes an
 * existing account, and the bootstrap admin must change the password on first login.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SuperAdminBootstrap implements ApplicationRunner {

	private final IamProperties properties;
	private final AppUserRepository userRepository;
	private final RoleRepository roleRepository;
	private final UserRoleRepository userRoleRepository;
	private final PasswordHistoryRepository passwordHistoryRepository;
	private final PasswordEncoder passwordEncoder;
	private final PasswordPolicy passwordPolicy;
	private final AuditService auditService;

	@Override
	@Transactional
	public void run(ApplicationArguments args) {
		if (userRoleRepository.existsActiveHolderOfRole(SystemRoles.SUPER_ADMIN)) {
			return;
		}

		IamProperties.Bootstrap config = properties.bootstrap();
		if (isBlank(config.adminEmail()) || isBlank(config.adminPassword())) {
			log.warn("No SUPER_ADMIN exists. Set BOOTSTRAP_ADMIN_EMAIL and BOOTSTRAP_ADMIN_PASSWORD to create one.");
			return;
		}

		String email = config.adminEmail().trim().toLowerCase();
		if (userRepository.existsByEmailIgnoreCase(email)) {
			// Promoting an existing (possibly customer) account would be a privilege escalation path.
			throw new IllegalStateException("BOOTSTRAP_ADMIN_EMAIL belongs to an existing account; "
					+ "use a dedicated email for the bootstrap SUPER_ADMIN");
		}

		List<String> violations = passwordPolicy.violations(config.adminPassword(), email);
		if (!violations.isEmpty()) {
			throw new IllegalStateException("BOOTSTRAP_ADMIN_PASSWORD does not meet the password policy: " + violations);
		}

		Role superAdmin = roleRepository.findByName(SystemRoles.SUPER_ADMIN)
				.orElseThrow(() -> new IllegalStateException("SUPER_ADMIN role missing - did the migrations run?"));

		Instant now = Instant.now();
		AppUser admin = new AppUser();
		admin.setFirstName(config.adminFirstName());
		admin.setLastName(config.adminLastName());
		admin.setEmail(email);
		admin.setPasswordHash(passwordEncoder.encode(config.adminPassword()));
		admin.setPasswordChangedAt(now);
		admin.setUserType(UserType.BACK_OFFICE);
		admin.setStatus(UserStatus.ACTIVE);
		admin.setEmailVerified(true);
		admin.setEmailVerifiedAt(now);
		admin.setForcePasswordChange(true);
		admin = userRepository.save(admin);

		userRoleRepository.save(new UserRole(admin, superAdmin, null));
		passwordHistoryRepository.save(new PasswordHistory(admin, admin.getPasswordHash()));
		auditService.record(null, AuditAction.USER_CREATED, "USER", admin.getId(), null,
				Map.of("email", email, "userType", UserType.BACK_OFFICE, "roles", List.of(SystemRoles.SUPER_ADMIN),
						"source", "BOOTSTRAP"));

		log.info("Bootstrap SUPER_ADMIN created for {} (password change required on first login)", email);
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}
}
