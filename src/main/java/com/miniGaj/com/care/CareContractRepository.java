package com.miniGaj.com.care;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface CareContractRepository extends JpaRepository<CareContract, Long>, JpaSpecificationExecutor<CareContract> {

	Optional<CareContract> findByUuid(UUID uuid);

	List<CareContract> findByStatusAndEndDateBefore(CareContract.Status status, LocalDate day);

	List<CareContract> findByStatusAndNextInspectionDueBeforeOrderByNextInspectionDueAsc(CareContract.Status status,
			LocalDate day);
}
