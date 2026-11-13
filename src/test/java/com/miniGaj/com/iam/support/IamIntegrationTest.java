package com.miniGaj.com.iam.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.miniGaj.com.iam.config.IamProperties;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.entity.UserPermission;
import com.miniGaj.com.iam.entity.UserRole;
import com.miniGaj.com.iam.enums.PermissionEffect;
import com.miniGaj.com.iam.enums.PermissionScope;
import com.miniGaj.com.iam.enums.UserStatus;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.iam.mail.EmailMessage;
import com.miniGaj.com.iam.repository.AppUserRepository;
import com.miniGaj.com.iam.repository.PermissionRepository;
import com.miniGaj.com.iam.repository.UserPermissionRepository;
import com.miniGaj.com.iam.repository.RoleRepository;
import com.miniGaj.com.iam.repository.UserRoleRepository;
import com.miniGaj.com.iam.security.AccessProfileService;

import tools.jackson.databind.json.JsonMapper;

/**
 * Base for IAM integration tests: real HTTP layer, security chain and database
 * (local schema mg_spe_test, truncated before each test). Emails are captured.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(IamIntegrationTest.CapturedEmails.class)
public abstract class IamIntegrationTest {

	protected static final String PASSWORD = "StrongPassword@123";
	protected static final String NEW_PASSWORD = "EvenStronger#2026";

	/** Seed migrations, re-applied after each reset in Flyway order. */
	private static final List<ClassPathResource> SEEDS = List.of(
			new ClassPathResource("db/migration/V2__iam_seed_roles_permissions.sql"),
			new ClassPathResource("db/migration/V5__customer_plot_permissions.sql"),
			new ClassPathResource("db/migration/V8__agent_permissions.sql"),
			new ClassPathResource("db/migration/V11__property_permissions.sql"),
			new ClassPathResource("db/migration/V14__booking_payment_permissions.sql"),
			new ClassPathResource("db/migration/V17__care_reward_permissions.sql"));

	@TestConfiguration
	static class CapturedEmails {
		@Bean
		@Primary
		RecordingEmailGateway recordingEmailGateway() {
			return new RecordingEmailGateway();
		}

		@Bean
		@Primary
		FakeGoogleIdentityClient fakeGoogleIdentityClient() {
			return new FakeGoogleIdentityClient();
		}

		@Bean
		@Primary
		RecordingSmsGateway recordingSmsGateway() {
			return new RecordingSmsGateway();
		}
	}

	@Autowired protected MockMvc mvc;
	@Autowired protected JsonMapper jsonMapper;
	@Autowired protected JdbcTemplate jdbc;
	@Autowired protected RecordingEmailGateway emails;
	@Autowired protected FakeGoogleIdentityClient google;
	@Autowired protected RecordingSmsGateway sms;
	@Autowired protected AppUserRepository userRepository;
	@Autowired protected RoleRepository roleRepository;
	@Autowired protected UserRoleRepository userRoleRepository;
	@Autowired protected PermissionRepository permissionRepository;
	@Autowired protected UserPermissionRepository userPermissionRepository;
	@Autowired protected PasswordEncoder passwordEncoder;
	@Autowired protected IamProperties properties;
	@Autowired protected AccessProfileService accessProfileService;

	@BeforeEach
	void resetState() {
		// Cascades to every table referencing users (roles, sessions, tokens, attempts, audit).
		jdbc.execute("TRUNCATE TABLE mg_spe_test.users, mg_spe_test.teams, mg_spe_test.branches,"
				+ " mg_spe_test.roles, mg_spe_test.permissions, mg_spe_test.outbox_events, mg_spe_test.payment_webhook_events RESTART IDENTITY CASCADE");
		// Tests may edit roles/permissions; restore the real seed (same file Flyway runs).
		jdbc.execute((ConnectionCallback<Void>) connection -> {
			for (ClassPathResource seed : SEEDS) {
				ScriptUtils.executeSqlScript(connection, seed);
			}
			return null;
		});
		emails.clear();
		sms.clear();
		google.reset();
		// Ids restart at 1, so a profile cached by a previous test would belong to someone else.
		accessProfileService.evictAll();
	}

	// --- Requests -------------------------------------------------------

	protected ResultActions postJson(String path, Object body) throws Exception {
		return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(jsonMapper.writeValueAsString(body)));
	}

	protected ResultActions authed(MockHttpServletRequestBuilder request, String accessToken) throws Exception {
		return mvc.perform(request.header("Authorization", "Bearer " + accessToken));
	}

	protected Map<String, Object> registration(String email, String password) {
		Map<String, Object> body = new HashMap<>();
		body.put("firstName", "John");
		body.put("lastName", "Doe");
		body.put("email", email);
		body.put("phone", "+919999999999");
		body.put("password", password);
		body.put("acceptTerms", true);
		return body;
	}

	protected ResultActions register(String email, String password) throws Exception {
		return postJson("/api/v1/auth/customer/register", registration(email, password));
	}

	/** Registers and clicks the verification link, like a real customer. */
	protected void registerVerified(String email, String password) throws Exception {
		register(email, password).andExpect(status().isCreated());
		verifyEmailOf(email);
	}

	protected void verifyEmailOf(String email) throws Exception {
		postJson("/api/v1/auth/email/verify",
				Map.of("token", emails.lastToken(email, EmailMessage.Kind.EMAIL_VERIFICATION)))
				.andExpect(status().isOk());
	}

	protected ResultActions login(String path, String email, String password) throws Exception {
		return postJson(path, Map.of("email", email, "password", password));
	}

	protected String customerLogin(String email, String password) throws Exception {
		return login("/api/v1/auth/login", email, password).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
	}

	protected String backOfficeLogin(String email, String password) throws Exception {
		return login("/api/v1/auth/backoffice/login", email, password).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
	}

	protected ResultActions refresh(String refreshToken) throws Exception {
		return postJson("/api/v1/auth/refresh", Map.of("refreshToken", refreshToken));
	}

	// --- Phone sign-in ----------------------------------------------------

	/** POST /otp/send; returns the challenge id. {@code e164} is where the code goes. */
	protected String sendOtp(String phone) throws Exception {
		String body = postJson("/api/v1/auth/otp/send", Map.of("phone", phone)).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$.data.challengeId");
	}

	protected ResultActions verifyOtp(String challengeId, String code) throws Exception {
		return postJson("/api/v1/auth/otp/verify", Map.of("challengeId", challengeId, "code", code));
	}

	/** Full phone sign-up (send, verify, register); returns the register response body. */
	protected String phoneSignup(String phone, String e164, String firstName) throws Exception {
		String challengeId = sendOtp(phone);
		String verified = verifyOtp(challengeId, sms.lastCode(e164)).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		String signupToken = JsonPath.read(verified, "$.data.signupToken");
		Map<String, Object> body = new HashMap<>();
		body.put("signupToken", signupToken);
		body.put("firstName", firstName);
		body.put("acceptTerms", true);
		body.put("channel", "APP");
		return postJson("/api/v1/auth/otp/register", body).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
	}

	/** OTP login of an existing customer; returns the access token. */
	protected String otpLogin(String phone, String e164) throws Exception {
		String challengeId = sendOtp(phone);
		String body = verifyOtp(challengeId, sms.lastCode(e164)).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$.data.tokens.accessToken");
	}

	protected static String accessToken(String loginResponse) {
		return JsonPath.read(loginResponse, "$.data.accessToken");
	}

	protected static String refreshToken(String loginResponse) {
		return JsonPath.read(loginResponse, "$.data.refreshToken");
	}

	protected static String sessionId(String loginResponse) {
		return JsonPath.read(loginResponse, "$.data.sessionId");
	}

	// --- Fixtures -------------------------------------------------------

	protected AppUser createBackOfficeUser(String email, String roleName, boolean forcePasswordChange) {
		AppUser user = new AppUser();
		user.setFirstName("Test");
		user.setLastName("Employee");
		user.setEmail(email);
		user.setPasswordHash(passwordEncoder.encode(PASSWORD));
		user.setUserType(UserType.BACK_OFFICE);
		user.setStatus(UserStatus.ACTIVE);
		user.setEmailVerified(true);
		user.setForcePasswordChange(forcePasswordChange);
		user = userRepository.save(user);
		userRoleRepository.save(new UserRole(user, roleRepository.findByName(roleName).orElseThrow(), null));
		return user;
	}

	protected void addOverride(AppUser user, String permissionCode, PermissionEffect effect) {
		addOverride(user, permissionCode, effect, null);
	}

	protected void addOverride(AppUser user, String permissionCode, PermissionEffect effect, PermissionScope scope) {
		UserPermission override = new UserPermission();
		override.setUser(user);
		override.setPermission(permissionRepository.findByCode(permissionCode).orElseThrow());
		override.setEffect(effect);
		override.setScope(scope);
		userPermissionRepository.save(override);
	}

	protected long countRows(String fromWhere) {
		return jdbc.queryForObject("select count(*) from mg_spe_test." + fromWhere, Long.class);
	}
}
