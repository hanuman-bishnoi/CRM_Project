package com.agency.crm.inventory.repository;

import com.agency.crm.inventory.entity.Manufacturer;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ManufacturerRepository extends JpaRepository<Manufacturer, Long> {

    Optional<Manufacturer> findByIdAndDeletedAtIsNull(Long id);

    List<Manufacturer> findByDeletedAtIsNullOrderByNameAsc();

    List<Manufacturer> findByActiveTrueAndDeletedAtIsNullOrderByNameAsc();

    boolean existsByNameIgnoreCaseAndDeletedAtIsNull(String name);
}
