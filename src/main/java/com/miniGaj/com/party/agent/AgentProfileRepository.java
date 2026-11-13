package com.miniGaj.com.party.agent;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface AgentProfileRepository extends JpaRepository<AgentProfile, Long>, JpaSpecificationExecutor<AgentProfile> {

	Optional<AgentProfile> findByAgentCode(String agentCode);

	/** Agents strictly below the one with this path. */
	long countByPathStartingWithAndUserIdNot(String pathPrefix, Long userId);
}
