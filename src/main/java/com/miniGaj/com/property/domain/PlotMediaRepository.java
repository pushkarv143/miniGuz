package com.miniGaj.com.property.domain;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PlotMediaRepository extends JpaRepository<PlotMedia, Long> {

	List<PlotMedia> findByPlotIdOrderByCoverDescSortOrderAscIdAsc(Long plotId);

	Optional<PlotMedia> findByIdAndPlotId(Long id, Long plotId);

	long countByPlotId(Long plotId);
}
