package com.miniGaj.com.iam.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.miniGaj.com.iam.enums.PermissionScope;

class AccessScopeTest {

	private static final long ME = 1L, OTHER = 2L, MY_TEAM = 10L, OTHER_TEAM = 11L, MY_BRANCH = 100L, OTHER_BRANCH = 101L;

	private static AccessScope scope(PermissionScope scope) {
		return new AccessScope(scope, ME, MY_TEAM, MY_BRANCH);
	}

	@Test
	void ownCoversOnlyMyRecords() {
		assertThat(scope(PermissionScope.OWN).covers(new ResourceRef(ME, OTHER_TEAM, OTHER_BRANCH))).isTrue();
		assertThat(scope(PermissionScope.OWN).covers(new ResourceRef(OTHER, MY_TEAM, MY_BRANCH))).isFalse();
	}

	@Test
	void teamCoversMyTeamAndMyOwnRecords() {
		assertThat(scope(PermissionScope.TEAM).covers(new ResourceRef(OTHER, MY_TEAM, OTHER_BRANCH))).isTrue();
		assertThat(scope(PermissionScope.TEAM).covers(new ResourceRef(ME, OTHER_TEAM, OTHER_BRANCH))).isTrue();
		assertThat(scope(PermissionScope.TEAM).covers(new ResourceRef(OTHER, OTHER_TEAM, MY_BRANCH))).isFalse();
	}

	@Test
	void branchCoversMyBranchTeamAndOwnRecords() {
		assertThat(scope(PermissionScope.BRANCH).covers(new ResourceRef(OTHER, OTHER_TEAM, MY_BRANCH))).isTrue();
		assertThat(scope(PermissionScope.BRANCH).covers(new ResourceRef(OTHER, MY_TEAM, OTHER_BRANCH))).isTrue();
		assertThat(scope(PermissionScope.BRANCH).covers(new ResourceRef(OTHER, OTHER_TEAM, OTHER_BRANCH))).isFalse();
	}

	@Test
	void allCoversEverything() {
		assertThat(scope(PermissionScope.ALL).covers(new ResourceRef(OTHER, OTHER_TEAM, OTHER_BRANCH))).isTrue();
		assertThat(scope(PermissionScope.ALL).covers(new ResourceRef(null, null, null))).isTrue();
	}

	@Test
	void usersWithoutTeamOrBranchNeverMatchNullOwnership() {
		AccessScope noOrg = new AccessScope(PermissionScope.BRANCH, ME, null, null);
		assertThat(noOrg.covers(new ResourceRef(OTHER, null, null))).isFalse();
		assertThat(noOrg.covers(new ResourceRef(null, null, null))).isFalse();
	}
}
