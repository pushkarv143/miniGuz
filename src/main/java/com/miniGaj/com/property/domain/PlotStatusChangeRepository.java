package com.miniGaj.com.property.domain;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PlotStatusChangeRepository extends JpaRepository<PlotStatusChange, Long> {

	List<PlotStatusChange> findByPlotIdOrderByCreatedAtAscIdAsc(Long plotId);
}
