package com.miniGaj.com.iam.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.entity.Permission;
import com.miniGaj.com.iam.entity.Role;
import com.miniGaj.com.iam.entity.RolePermission;
import com.miniGaj.com.iam.entity.UserPermission;
import com.miniGaj.com.iam.entity.UserRole;
import com.miniGaj.com.iam.enums.PermissionEffect;
import com.miniGaj.com.iam.enums.PermissionScope;
import com.miniGaj.com.iam.enums.RecordStatus;
import com.miniGaj.com.iam.repository.RolePermissionRepository;
import com.miniGaj.com.iam.repository.UserPermissionRepository;
import com.miniGaj.com.iam.repository.UserRoleRepository;

/** DENY > user ALLOW > role > default deny, scope merging, inactive roles/permissions. */
class PermissionResolverTest {

	private static final long USER = 7L;

	private final UserRoleRepository userRoles = mock(UserRoleRepository.class);
	private final RolePermissionRepository rolePermissions = mock(RolePermissionRepository.class);
	private final UserPermissionRepository userPermissions = mock(UserPermissionRepository.class);
	private final PermissionResolver resolver = new PermissionResolver(userRoles, rolePermissions, userPermissions);

	private final List<UserRole> roles = new ArrayList<>();
	private final List<RolePermission> grants = new ArrayList<>();
	private final List<UserPermission> overrides = new ArrayList<>();
	private long ids = 1;

	@BeforeEach
	void wire() {
		when(userRoles.findByUserIdWithRole(USER)).thenReturn(roles);
		when(rolePermissions.findByRoleIdsWithPermission(any())).thenReturn(grants);
		when(userPermissions.findByUserIdWithPermission(USER)).thenReturn(overrides);
	}

	@Test
	void nothingAssignedMeansNothingAllowed() {
		EffectivePermissions result = resolver.resolve(USER);
		assertThat(result.granted()).isEmpty();
		assertThat(result.has("PROPERTY_VIEW")).isFalse();
	}

	@Test
	void rolesAreUnitedAndTheWidestScopeWins() {
		Role agent = role("SALES_AGENT", RecordStatus.ACTIVE);
		Role manager = role("SALES_MANAGER", RecordStatus.ACTIVE);
		grant(agent, "LEAD_VIEW", PermissionScope.OWN);
		grant(manager, "LEAD_VIEW", PermissionScope.TEAM);
		grant(agent, "PROPERTY_VIEW", PermissionScope.ALL);

		EffectivePermissions result = resolver.resolve(USER);
		assertThat(result.roles()).containsExactly("SALES_AGENT", "SALES_MANAGER");
		assertThat(result.scopeOf("LEAD_VIEW")).contains(PermissionScope.TEAM);
		assertThat(result.scopeOf("PROPERTY_VIEW")).contains(PermissionScope.ALL);
	}

	@Test
	void userDenyBeatsEverything() {
		Role admin = role("ADMIN", RecordStatus.ACTIVE);
		grant(admin, "LEAD_DELETE", PermissionScope.ALL);
		override("LEAD_DELETE", PermissionEffect.ALLOW, PermissionScope.ALL);
		override("LEAD_DELETE", PermissionEffect.DENY, null);

		EffectivePermissions result = resolver.resolve(USER);
		assertThat(result.has("LEAD_DELETE")).isFalse();
		assertThat(result.denied()).containsExactly("LEAD_DELETE");
	}

	@Test
	void userAllowAddsAndAnExplicitScopeReplacesTheRoleScope() {
		Role manager = role("SALES_MANAGER", RecordStatus.ACTIVE);
		grant(manager, "LEAD_VIEW", PermissionScope.TEAM);
		grant(manager, "LEAD_ASSIGN", PermissionScope.TEAM);
		override("REPORT_VIEW", PermissionEffect.ALLOW, null);                    // new, no scope -> ALL
		override("LEAD_VIEW", PermissionEffect.ALLOW, PermissionScope.OWN);       // narrowed
		override("LEAD_ASSIGN", PermissionEffect.ALLOW, null);                    // no scope -> keep TEAM

		EffectivePermissions result = resolver.resolve(USER);
		assertThat(result.scopeOf("REPORT_VIEW")).contains(PermissionScope.ALL);
		assertThat(result.scopeOf("LEAD_VIEW")).contains(PermissionScope.OWN);
		assertThat(result.scopeOf("LEAD_ASSIGN")).contains(PermissionScope.TEAM);
	}

	@Test
	void inactiveRolesAndPermissionsGrantNothing() {
		Role retired = role("OLD_ROLE", RecordStatus.INACTIVE);
		grant(retired, "PAYMENT_REFUND", PermissionScope.ALL);
		Role active = role("ACTIVE_ROLE", RecordStatus.ACTIVE);
		RolePermission disabled = grant(active, "REPORT_EXPORT", PermissionScope.ALL);
		disabled.getPermission().setStatus(RecordStatus.INACTIVE);
		UserPermission disabledAllow = override("SETTINGS_UPDATE", PermissionEffect.ALLOW, null);
		disabledAllow.getPermission().setStatus(RecordStatus.INACTIVE);

		EffectivePermissions result = resolver.resolve(USER);
		assertThat(result.roles()).containsExactly("ACTIVE_ROLE");
		assertThat(result.granted()).isEmpty();
	}

	// ------------------------------------------------------------------

	private Role role(String name, RecordStatus status) {
		Role role = new Role();
		role.setId(ids++);
		role.setName(name);
		role.setStatus(status);
		AppUser user = new AppUser();
		user.setId(USER);
		roles.add(new UserRole(user, role, null));
		return role;
	}

	private RolePermission grant(Role role, String code, PermissionScope scope) {
		RolePermission rp = new RolePermission();
		rp.setRole(role);
		rp.setPermission(permission(code));
		rp.setScope(scope);
		// The repository only returns grants of the roles asked for; inactive roles are filtered before the query.
		if (role.getStatus() == RecordStatus.ACTIVE) {
			grants.add(rp);
		}
		return rp;
	}

	private UserPermission override(String code, PermissionEffect effect, PermissionScope scope) {
		UserPermission up = new UserPermission();
		up.setPermission(permission(code));
		up.setEffect(effect);
		up.setScope(scope);
		overrides.add(up);
		return up;
	}

	private Permission permission(String code) {
		Permission p = new Permission();
		p.setId(ids++);
		p.setCode(code);
		p.setStatus(RecordStatus.ACTIVE);
		return p;
	}
}
