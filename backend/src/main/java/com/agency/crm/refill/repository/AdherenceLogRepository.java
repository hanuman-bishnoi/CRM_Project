package com.agency.crm.refill.repository;

import com.agency.crm.refill.entity.AdherenceLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AdherenceLogRepository extends JpaRepository<AdherenceLog, Long> {

    Optional<AdherenceLog> findByIdAndDeletedAtIsNull(Long id);

    List<AdherenceLog> findByPatientIdAndDeletedAtIsNullOrderByCheckDateDesc(Long patientId);
}
