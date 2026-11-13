package com.miniGaj.com.iam.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.entity.LoginAttempt;
import com.miniGaj.com.iam.enums.LoginMethod;
import com.miniGaj.com.iam.repository.LoginAttemptRepository;

import lombok.RequiredArgsConstructor;

/** Records every login attempt (successful or not) for security monitoring. */
@Service
@RequiredArgsConstructor
public class LoginAttemptService {

	public static final String UNKNOWN_ACCOUNT = "UNKNOWN_ACCOUNT";
	public static final String BAD_PASSWORD = "BAD_PASSWORD";
	public static final String TEMPORARILY_LOCKED = "TEMPORARILY_LOCKED";
	public static final String ACCOUNT_LOCKED = "ACCOUNT_LOCKED";
	public static final String ACCOUNT_INACTIVE = "ACCOUNT_INACTIVE";
	public static final String EMAIL_NOT_VERIFIED = "EMAIL_NOT_VERIFIED";

	private final LoginAttemptRepository loginAttemptRepository;

	@Transactional
	public void success(Long userId, String email, LoginMethod method) {
		save(userId, email, method, true, null);
	}

	@Transactional
	public void failure(Long userId, String email, LoginMethod method, String reason) {
		save(userId, email, method, false, reason);
	}

	private void save(Long userId, String email, LoginMethod method, boolean success, String reason) {
		ClientInfo client = ClientInfo.current();
		LoginAttempt attempt = new LoginAttempt();
		attempt.setUserId(userId);
		attempt.setEmail(email);
		attempt.setLoginMethod(method);
		attempt.setSuccess(success);
		attempt.setFailureReason(reason);
		attempt.setIpAddress(client.ipAddress());
		attempt.setUserAgent(client.userAgent());
		loginAttemptRepository.save(attempt);
	}
}
