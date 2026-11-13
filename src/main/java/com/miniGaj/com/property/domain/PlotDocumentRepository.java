package com.miniGaj.com.property.domain;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PlotDocumentRepository extends JpaRepository<PlotDocument, Long> {

	List<PlotDocument> findByPlotIdOrderByIdAsc(Long plotId);

	Optional<PlotDocument> findByIdAndPlotId(Long id, Long plotId);
}
