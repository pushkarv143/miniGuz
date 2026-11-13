package com.miniGaj.com.party.agent;

import java.util.Optional;

import org.springframework.stereotype.Component;

import com.miniGaj.com.iam.service.InvitationGate;

import lombok.RequiredArgsConstructor;

/**
 * An agent's login is only invited once the agent is approved: a pending or
 * rejected agent must not get in through "Resend invitation" or an old link.
 */
@Component
@RequiredArgsConstructor
class AgentInvitationGate implements InvitationGate {

	private final AgentProfileRepository agentRepository;

	@Override
	public Optional<String> blockReason(Long userId) {
		return agentRepository.findById(userId).flatMap(profile -> switch (profile.getStatus()) {
			case PENDING_APPROVAL -> Optional.of("This agent is waiting for approval; the invitation is sent once a manager approves");
			case REJECTED -> Optional.of("This agent was rejected and cannot activate an account");
			default -> Optional.empty();
		});
	}
}
