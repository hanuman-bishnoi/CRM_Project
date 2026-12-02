package com.agency.crm.inventory.repository;

import com.agency.crm.inventory.entity.Supplier;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface SupplierRepository extends JpaRepository<Supplier, Long> {

    Optional<Supplier> findByIdAndDeletedAtIsNull(Long id);

    Optional<Supplier> findByCodeAndDeletedAtIsNull(String code);

    Page<Supplier> findByDeletedAtIsNull(Pageable pageable);

    List<Supplier> findByActiveTrueAndDeletedAtIsNullOrderByNameAsc();

    /** Suppliers whose drug licence is about to lapse, for the compliance alert. */
    List<Supplier> findByLicenseExpiryBeforeAndActiveTrueAndDeletedAtIsNull(LocalDate date);

    boolean existsByCodeAndDeletedAtIsNull(String code);
}
