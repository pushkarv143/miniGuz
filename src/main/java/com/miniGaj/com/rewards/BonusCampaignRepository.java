package com.miniGaj.com.rewards;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface BonusCampaignRepository extends JpaRepository<BonusCampaign, Long> {

	List<BonusCampaign> findAllByOrderByStartsOnDesc();
}
