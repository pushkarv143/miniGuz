package com.miniGaj.com.portfolio;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PlotValuationRepository extends JpaRepository<PlotValuation, Long> {

	Optional<PlotValuation> findFirstByPlotIdOrderByValuedOnDescIdDesc(Long plotId);

	List<PlotValuation> findByPlotIdOrderByValuedOnDescIdDesc(Long plotId);
}
