package com.miniGaj.com.rewards;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface RewardRepository extends JpaRepository<Reward, Long> {

	List<Reward> findByUserIdOrderByCreatedAtDesc(Long userId);

	boolean existsByUserIdAndTypeAndSourceRef(Long userId, Reward.Type type, String sourceRef);

	List<Reward> findByStatusAndExpiresOnBefore(Reward.Status status, LocalDate day);
}
