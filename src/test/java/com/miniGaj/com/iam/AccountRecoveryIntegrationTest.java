package com.miniGaj.com.iam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.entity.UserRole;
import com.miniGaj.com.iam.enums.UserStatus;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.iam.mail.EmailMessage.Kind;
import com.miniGaj.com.iam.security.SecureTokens;
import com.miniGaj.com.iam.service.InvitationService;
import com.miniGaj.com.iam.support.IamIntegrationTest;

/** Email verification, forgot/reset password and back-office invitations. */
class AccountRecoveryIntegrationTest extends IamIntegrationTest {

	private static final String RESET_SENT = "If an account exists for this email, a password reset link has been sent.";
	private static final String VERIFICATION_SENT = "If this email needs verification, a new link has been sent.";

	@Autowired private InvitationService invitationService;

	// ------------------------------------------------------------------
	// Email verification
	// ------------------------------------------------------------------

	@Test
	void verificationLinkIsSingleUse() throws Exception {
		register("john@example.com", PASSWORD).andExpect(status().isCreated());
		assertThat(emails.lastLink("john@example.com", Kind.EMAIL_VERIFICATION))
				.startsWith("http://localhost:3000/verify-email?token=");
		String token = emails.lastToken("john@example.com", Kind.EMAIL_VERIFICATION);
		assertThat(countRows("email_verification_tokens where token_hash = '" + token + "'"))
				.as("raw token is never stored").isZero();

		verify(token).andExpect(status().isOk());
		assertThat(user("john@example.com").isEmailVerified()).isTrue();
		assertThat(countRows("audit_logs where action = 'EMAIL_VERIFIED'")).isEqualTo(1);

		verify(token).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("EMAIL_VERIFICATION_INVALID"));
		verify("garbage").andExpect(status().isBadRequest());
	}

	@Test
	void resendIssuesANewLinkAndRetiresTheOldOne() throws Exception {
		register("john@example.com", PASSWORD);
		String first = emails.lastToken("john@example.com", Kind.EMAIL_VERIFICATION);

		postJson("/api/v1/auth/email/resend-verification", Map.of("email", "john@example.com"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.message").value(VERIFICATION_SENT));
		String second = emails.lastToken("john@example.com", Kind.EMAIL_VERIFICATION);
		assertThat(second).isNotEqualTo(first);

		verify(first).andExpect(status().isBadRequest());
		verify(second).andExpect(status().isOk());
	}

	@Test
	void resendNeverRevealsWhetherAnAccountExists() throws Exception {
		registerVerified("verified@example.com", PASSWORD);
		emails.clear();

		for (String email : new String[] { "nobody@example.com", "verified@example.com" }) {
			postJson("/api/v1/auth/email/resend-verification", Map.of("email", email))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.message").value(VERIFICATION_SENT));
		}
		assertThat(emails.sentTo("nobody@example.com", Kind.EMAIL_VERIFICATION)).isEmpty();
		assertThat(emails.sentTo("verified@example.com", Kind.EMAIL_VERIFICATION)).isEmpty();
	}

	// ------------------------------------------------------------------
	// Forgot / reset password
	// ------------------------------------------------------------------

	@Test
	void forgotPasswordGivesTheSameAnswerForUnknownEmails() throws Exception {
		registerVerified("john@example.com", PASSWORD);
		for (String email : new String[] { "nobody@example.com", "john@example.com" }) {
			forgot(email).andExpect(status().isOk()).andExpect(jsonPath("$.message").value(RESET_SENT));
		}
		assertThat(emails.sentTo("nobody@example.com", Kind.PASSWORD_RESET)).isEmpty();
		assertThat(emails.sentTo("john@example.com", Kind.PASSWORD_RESET)).hasSize(1);
		assertThat(emails.lastLink("john@example.com", Kind.PASSWORD_RESET))
				.startsWith("http://localhost:3000/reset-password?token=");
	}

	@Test
	void resetChangesPasswordSignsOutEverywhereAndIsSingleUse() throws Exception {
		registerVerified("john@example.com", PASSWORD);
		String session = customerLogin("john@example.com", PASSWORD);
		forgot("john@example.com");
		String token = emails.lastToken("john@example.com", Kind.PASSWORD_RESET);

		// A rejected password does not burn the link.
		reset(token, "weak").andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.error.code").value("WEAK_PASSWORD"));
		reset(token, PASSWORD).andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.error.code").value("PASSWORD_REUSED"));

		reset(token, NEW_PASSWORD).andExpect(status().isOk());

		authed(get("/api/v1/auth/me"), accessToken(session)).andExpect(status().isUnauthorized());
		refresh(refreshToken(session)).andExpect(status().isUnauthorized());
		login("/api/v1/auth/login", "john@example.com", PASSWORD).andExpect(status().isUnauthorized());
		customerLogin("john@example.com", NEW_PASSWORD);

		reset(token, "Another#Password9").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("PASSWORD_RESET_INVALID"));
		assertThat(countRows("audit_logs where action = 'PASSWORD_RESET'")).isEqualTo(1);
	}

	@Test
	void resetUnlocksAccountAndVerifiesEmail() throws Exception {
		register("john@example.com", PASSWORD);
		AppUser user = user("john@example.com");
		user.setLockedUntil(java.time.Instant.now().plusSeconds(600));
		userRepository.save(user);

		forgot("john@example.com");
		reset(emails.lastToken("john@example.com", Kind.PASSWORD_RESET), NEW_PASSWORD).andExpect(status().isOk());

		AppUser after = user("john@example.com");
		assertThat(after.getLockedUntil()).isNull();
		assertThat(after.isEmailVerified()).isTrue();
		customerLogin("john@example.com", NEW_PASSWORD);
	}

	@Test
	void expiredResetLinkIsRejected() throws Exception {
		registerVerified("john@example.com", PASSWORD);
		forgot("john@example.com");
		String token = emails.lastToken("john@example.com", Kind.PASSWORD_RESET);
		jdbc.update("update mg_spe_test.password_reset_tokens set expires_at = now() - interval '1 minute'"
				+ " where token_hash = ?", SecureTokens.hash(token));

		reset(token, NEW_PASSWORD).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("PASSWORD_RESET_EXPIRED"));
	}

	@Test
	void backOfficeResetLinkPointsToTheAdminPortal() throws Exception {
		createBackOfficeUser("rahul@company.com", "SALES_AGENT", false);
		forgot("rahul@company.com");
		assertThat(emails.lastLink("rahul@company.com", Kind.PASSWORD_RESET))
				.startsWith("http://localhost:3001/reset-password?token=");
	}

	// ------------------------------------------------------------------
	// Invitations
	// ------------------------------------------------------------------

	@Test
	void invitedEmployeeActivatesAccountBySettingAPassword() throws Exception {
		AppUser rahul = pendingEmployee("rahul@company.com");
		invitationService.invite(rahul, null);
		assertThat(emails.lastLink("rahul@company.com", Kind.INVITATION))
				.startsWith("http://localhost:3001/activate-account?token=");
		String token = emails.lastToken("rahul@company.com", Kind.INVITATION);

		// Cannot log in before activation.
		login("/api/v1/auth/backoffice/login", "rahul@company.com", PASSWORD).andExpect(status().isUnauthorized());

		postJson("/api/v1/auth/invitation/validate", Map.of("token", token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.email").value("rahul@company.com"))
				.andExpect(jsonPath("$.data.firstName").value("Rahul"));

		accept(token, "weak").andExpect(status().isUnprocessableContent());
		accept(token, PASSWORD).andExpect(status().isOk());

		AppUser active = user("rahul@company.com");
		assertThat(active.getStatus()).isEqualTo(UserStatus.ACTIVE);
		assertThat(active.isEmailVerified()).isTrue();
		backOfficeLogin("rahul@company.com", PASSWORD);

		accept(token, NEW_PASSWORD).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("INVALID_INVITATION"));
	}

	@Test
	void reInvitingRetiresTheOldLinkAndExpiredLinksAreRejected() throws Exception {
		AppUser rahul = pendingEmployee("rahul@company.com");
		invitationService.invite(rahul, null);
		String first = emails.lastToken("rahul@company.com", Kind.INVITATION);
		invitationService.invite(rahul, null);
		String second = emails.lastToken("rahul@company.com", Kind.INVITATION);

		accept(first, PASSWORD).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("INVALID_INVITATION"));

		jdbc.update("update mg_spe_test.invitation_tokens set expires_at = now() - interval '1 minute'"
				+ " where token_hash = ?", SecureTokens.hash(second));
		accept(second, PASSWORD).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("INVITATION_EXPIRED"));
	}

	// ------------------------------------------------------------------
	// Helpers
	// ------------------------------------------------------------------

	private ResultActions verify(String token) throws Exception {
		return postJson("/api/v1/auth/email/verify", Map.of("token", token));
	}

	private ResultActions forgot(String email) throws Exception {
		return postJson("/api/v1/auth/password/forgot", Map.of("email", email));
	}

	private ResultActions reset(String token, String newPassword) throws Exception {
		return postJson("/api/v1/auth/password/reset", Map.of("token", token, "newPassword", newPassword));
	}

	private ResultActions accept(String token, String password) throws Exception {
		return postJson("/api/v1/auth/invitation/accept", Map.of("token", token, "password", password));
	}

	private AppUser user(String email) {
		return userRepository.findByEmailIgnoreCase(email).orElseThrow();
	}

	/** What the phase 5 admin API will create: a back-office user with no password yet. */
	private AppUser pendingEmployee(String email) {
		AppUser user = new AppUser();
		user.setFirstName("Rahul");
		user.setLastName("Sharma");
		user.setEmail(email);
		user.setUserType(UserType.BACK_OFFICE);
		user.setStatus(UserStatus.PENDING_INVITATION);
		user = userRepository.save(user);
		userRoleRepository.save(new UserRole(user, roleRepository.findByName("SALES_AGENT").orElseThrow(), null));
		return user;
	}
}
