package com.miniGaj.com.care;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CareInspectionRepository extends JpaRepository<CareInspection, Long> {

	List<CareInspection> findByContractIdOrderByInspectedOnDescIdDesc(Long contractId);

	Optional<CareInspection> findByIdAndContractId(Long id, Long contractId);
}
