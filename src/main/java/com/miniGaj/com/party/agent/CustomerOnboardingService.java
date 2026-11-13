package com.miniGaj.com.party.agent;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.config.PhoneAuthProperties;
import com.miniGaj.com.iam.entity.AppUser;
import com.miniGaj.com.iam.enums.AuditAction;
import com.miniGaj.com.iam.enums.SignupChannel;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.repository.AppUserRepository;
import com.miniGaj.com.iam.security.AuthenticatedUser;
import com.miniGaj.com.iam.security.PhoneNumbers;
import com.miniGaj.com.iam.service.AuditService;
import com.miniGaj.com.iam.service.AuthService;
import com.miniGaj.com.party.agent.AgentDtos.OnboardCustomerRequest;
import com.miniGaj.com.party.agent.AgentDtos.OnboardedCustomer;

import lombok.RequiredArgsConstructor;

/**
 * Offline / assisted onboarding (the original agent-created customers): an agent
 * creates the account with the customer's mobile number. No password is set and
 * nothing is emailed - the customer simply signs in with an OTP to that number,
 * which proves it and claims the account. The agent is recorded as onboarder, so
 * their CUSTOMER_VIEW (OWN) scope reaches the customer and sales are attributed.
 */
@Service
@RequiredArgsConstructor
public class CustomerOnboardingService {

	private final AppUserRepository userRepository;
	private final AuthService authService;
	private final AuditService auditService;
	private final PhoneAuthProperties phoneProperties;

	@Transactional
	public OnboardedCustomer onboard(AuthenticatedUser caller, OnboardCustomerRequest request) {
		String phone = PhoneNumbers.normalize(request.phone(), phoneProperties.defaultCountryCode())
				.orElseThrow(() -> new ApiException(ErrorCode.VALIDATION_FAILED, "Invalid phone number",
						List.of(Map.of("field", "phone", "message", "is not a valid mobile number"))));
		// One customer per number, verified or not: no duplicate stubs for the same person.
		if (userRepository.existsByPhoneAndUserTypeAndDeletedAtIsNull(phone, UserType.CUSTOMER)) {
			throw new ApiException(ErrorCode.PHONE_IN_USE, "A customer with this phone number already exists");
		}
		String email = request.email() == null || request.email().isBlank() ? null : request.email().trim().toLowerCase();
		if (email != null && userRepository.existsByEmailIgnoreCase(email)) {
			throw new ApiException(ErrorCode.DUPLICATE_EMAIL);
		}

		AppUser customer = new AppUser();
		customer.setFirstName(request.firstName().trim());
		customer.setLastName(request.lastName() == null || request.lastName().isBlank() ? null : request.lastName().trim());
		customer.setPhone(phone);
		customer.setEmail(email);
		customer.setCreatedBy(caller.userId());
		customer = authService.createCustomer(customer, "ASSISTED_ONBOARDING");
		// Terms are accepted by the customer at their first sign-in, not by the agent.
		authService.publishRegistered(customer, SignupChannel.ADMIN_PANEL, caller.userId(), false, false, null);
		auditService.record(caller.userId(), AuditAction.CUSTOMER_ONBOARDED, "USER", customer.getId(), null,
				Map.of("phone", PhoneNumbers.mask(phone)));
		return new OnboardedCustomer(customer.getId(), customer.getFirstName(), customer.getLastName(), phone, email,
				caller.userId());
	}
}
