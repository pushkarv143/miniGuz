package com.miniGaj.com.property.domain;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.miniGaj.com.property.VerificationCheck;

public interface PlotCheckRepository extends JpaRepository<PlotCheck, Long> {

	List<PlotCheck> findByPlotId(Long plotId);

	Optional<PlotCheck> findByPlotIdAndCheck(Long plotId, VerificationCheck check);
}
