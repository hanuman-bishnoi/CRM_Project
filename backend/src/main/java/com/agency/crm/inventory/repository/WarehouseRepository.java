package com.agency.crm.inventory.repository;

import com.agency.crm.inventory.entity.Warehouse;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface WarehouseRepository extends JpaRepository<Warehouse, Long> {

    Optional<Warehouse> findByIdAndDeletedAtIsNull(Long id);

    Optional<Warehouse> findByCodeAndDeletedAtIsNull(String code);

    Optional<Warehouse> findFirstByDefaultWarehouseTrueAndDeletedAtIsNull();

    List<Warehouse> findByDeletedAtIsNullOrderByNameAsc();

    List<Warehouse> findByActiveTrueAndDeletedAtIsNullOrderByNameAsc();

    boolean existsByCodeAndDeletedAtIsNull(String code);
}
