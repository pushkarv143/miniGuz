package com.miniGaj.com.rewards;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.miniGaj.com.iam.api.ApiResponse;
import com.miniGaj.com.iam.security.AuthenticatedUser;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.iam.security.RequirePermission;
import com.miniGaj.com.rewards.RewardDtos.CampaignRequest;
import com.miniGaj.com.rewards.RewardDtos.GrantRequest;
import com.miniGaj.com.rewards.RewardDtos.MyRewards;
import com.miniGaj.com.rewards.RewardDtos.RedeemRequest;
import com.miniGaj.com.rewards.RewardDtos.RewardView;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Rewards", description = "Referral rewards and bonus campaigns")
public class RewardController {

	private final RewardService rewardService;

	@Operation(summary = "My rewards", description = "Credits from referrals and campaigns, with the usable balance.")
	@RequirePermission(PermissionCodes.PROFILE_VIEW_OWN)
	@GetMapping("/me/rewards")
	public ApiResponse<MyRewards> mine(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller) {
		return ApiResponse.ok(rewardService.mine(caller.userId()));
	}

	@Operation(summary = "Bonus campaigns")
	@RequirePermission(PermissionCodes.REWARD_MANAGE)
	@GetMapping("/rewards/campaigns")
	public ApiResponse<List<BonusCampaign>> campaigns() {
		return ApiResponse.ok(rewardService.campaigns());
	}

	@Operation(summary = "Create a bonus campaign")
	@RequirePermission(PermissionCodes.REWARD_MANAGE)
	@PostMapping("/rewards/campaigns")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<BonusCampaign> createCampaign(@Valid @RequestBody CampaignRequest request) {
		return ApiResponse.ok(rewardService.createCampaign(request));
	}

	@Operation(summary = "Grant a campaign bonus to a customer", description = "Once per customer and campaign.")
	@RequirePermission(PermissionCodes.REWARD_MANAGE)
	@PostMapping("/rewards/grants")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<RewardView> grant(@Valid @RequestBody GrantRequest request) {
		return ApiResponse.ok(RewardDtos.view(rewardService.grant(request.campaignId(), request.userId())));
	}

	@Operation(summary = "Redeem a credit", description = "Marks an available credit as used, with a reference.")
	@RequirePermission(PermissionCodes.REWARD_MANAGE)
	@PostMapping("/rewards/{rewardId}/redeem")
	public ApiResponse<RewardView> redeem(@PathVariable Long rewardId, @Valid @RequestBody RedeemRequest request) {
		return ApiResponse.ok(RewardDtos.view(rewardService.redeem(rewardId, request.reference())));
	}
}
