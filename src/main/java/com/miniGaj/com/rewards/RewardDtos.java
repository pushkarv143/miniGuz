package com.miniGaj.com.rewards;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public final class RewardDtos {

	private RewardDtos() {
	}

	public record CampaignRequest(@NotBlank @Size(max = 100) String name, @NotBlank @Size(max = 30) String category,
			@NotNull @Positive @Digits(integer = 17, fraction = 2) BigDecimal amount, @NotNull LocalDate startsOn,
			@NotNull LocalDate endsOn, @Positive Integer validDays) {
	}

	public record GrantRequest(@NotNull Long campaignId, @NotNull Long userId) {
	}

	public record RedeemRequest(@NotBlank @Size(max = 100) String reference) {
	}

	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record RewardView(Long id, Reward.Type type, BigDecimal amount, Reward.Status status, LocalDate expiresOn,
			Instant redeemedAt, String redeemedRef, Instant createdAt) {
	}

	public record MyRewards(BigDecimal availableBalance, List<RewardView> rewards) {
	}

	static RewardView view(Reward r) {
		return new RewardView(r.getId(), r.getType(), r.getAmount(), r.getStatus(), r.getExpiresOn(), r.getRedeemedAt(),
				r.getRedeemedRef(), r.getCreatedAt());
	}
}
