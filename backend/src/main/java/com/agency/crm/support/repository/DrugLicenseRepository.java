package com.agency.crm.support.repository;

import com.agency.crm.support.entity.DrugLicense;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import java.util.Optional;

public interface DrugLicenseRepository extends JpaRepository<DrugLicense, Long>,
        JpaSpecificationExecutor<DrugLicense> {
    Optional<DrugLicense> findByIdAndDeletedAtIsNull(Long id);
    boolean existsByLicenseTypeAndLicenseNoAndIdNot(DrugLicense.LicenseType type, String number, Long id);
    java.util.List<DrugLicense> findByStatusInAndDeletedAtIsNull(java.util.Collection<DrugLicense.Status> statuses);
}
