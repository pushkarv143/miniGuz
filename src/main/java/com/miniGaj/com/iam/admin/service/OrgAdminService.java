package com.miniGaj.com.iam.admin.service;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.admin.dto.OrgDtos.BranchView;
import com.miniGaj.com.iam.admin.dto.OrgDtos.CreateBranchRequest;
import com.miniGaj.com.iam.admin.dto.OrgDtos.CreateTeamRequest;
import com.miniGaj.com.iam.admin.dto.OrgDtos.TeamView;
import com.miniGaj.com.iam.entity.Branch;
import com.miniGaj.com.iam.entity.Team;
import com.miniGaj.com.iam.enums.AuditAction;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.repository.BranchRepository;
import com.miniGaj.com.iam.repository.TeamRepository;
import com.miniGaj.com.iam.service.AuditService;

import lombok.RequiredArgsConstructor;

/** Minimal branch / team management, so users can be placed where TEAM and BRANCH scopes apply. */
@Service
@RequiredArgsConstructor
public class OrgAdminService {

	private final BranchRepository branchRepository;
	private final TeamRepository teamRepository;
	private final AuditService auditService;

	@Transactional(readOnly = true)
	public List<BranchView> branches() {
		return branchRepository.findAllByOrderByNameAsc().stream().map(OrgAdminService::view).toList();
	}

	@Transactional
	public BranchView createBranch(Long actorId, CreateBranchRequest request) {
		if (branchRepository.existsByCodeIgnoreCase(request.code())) {
			throw new ApiException(ErrorCode.CONFLICT, "Branch " + request.code() + " already exists");
		}
		Branch branch = new Branch();
		branch.setCode(request.code());
		branch.setName(request.name().trim());
		branch = branchRepository.save(branch);
		auditService.record(actorId, AuditAction.SETTINGS_UPDATED, "BRANCH", branch.getId(), null,
				Map.of("code", branch.getCode(), "name", branch.getName()));
		return view(branch);
	}

	@Transactional(readOnly = true)
	public List<TeamView> teams(Long branchId) {
		loadBranch(branchId);
		return teamRepository.findByBranch_IdOrderByNameAsc(branchId).stream().map(OrgAdminService::view).toList();
	}

	@Transactional
	public TeamView createTeam(Long actorId, Long branchId, CreateTeamRequest request) {
		Branch branch = loadBranch(branchId);
		if (teamRepository.existsByBranch_IdAndNameIgnoreCase(branchId, request.name().trim())) {
			throw new ApiException(ErrorCode.CONFLICT, "Team " + request.name() + " already exists in this branch");
		}
		Team team = new Team();
		team.setBranch(branch);
		team.setName(request.name().trim());
		team = teamRepository.save(team);
		auditService.record(actorId, AuditAction.SETTINGS_UPDATED, "TEAM", team.getId(), null,
				Map.of("branchId", branchId, "name", team.getName()));
		return view(team);
	}

	private Branch loadBranch(Long branchId) {
		return branchRepository.findById(branchId)
				.orElseThrow(() -> new ApiException(ErrorCode.VALIDATION_FAILED, "Branch " + branchId + " not found"));
	}

	private static BranchView view(Branch b) {
		return new BranchView(b.getId(), b.getCode(), b.getName(), b.getStatus().name());
	}

	private static TeamView view(Team t) {
		return new TeamView(t.getId(), t.getBranch().getId(), t.getName(), t.getStatus().name());
	}
}
