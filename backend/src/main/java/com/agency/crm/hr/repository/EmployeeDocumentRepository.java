package com.agency.crm.hr.repository;

import com.agency.crm.hr.entity.EmployeeDocument;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface EmployeeDocumentRepository extends JpaRepository<EmployeeDocument, Long> {

    Optional<EmployeeDocument> findByIdAndDeletedAtIsNull(Long id);

    List<EmployeeDocument> findByEmployeeIdAndDeletedAtIsNullOrderByDocTypeAsc(Long employeeId);

    /** Documents about to expire, for the HR reminder job. */
    List<EmployeeDocument> findByExpiresOnBetweenAndDeletedAtIsNull(LocalDate from, LocalDate to);

    long countByEmployeeIdAndVerifiedFalseAndDeletedAtIsNull(Long employeeId);
}
