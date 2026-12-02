package com.agency.crm.inventory.repository;

import com.agency.crm.inventory.entity.MedicineCategory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MedicineCategoryRepository extends JpaRepository<MedicineCategory, Long> {

    Optional<MedicineCategory> findByIdAndDeletedAtIsNull(Long id);

    List<MedicineCategory> findByDeletedAtIsNullOrderByNameAsc();

    List<MedicineCategory> findByActiveTrueAndDeletedAtIsNullOrderByNameAsc();

    boolean existsByNameIgnoreCaseAndDeletedAtIsNull(String name);
}
