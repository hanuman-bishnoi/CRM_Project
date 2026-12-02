package com.agency.crm.inventory.repository;

import com.agency.crm.inventory.entity.InventoryStock;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface InventoryStockRepository extends JpaRepository<InventoryStock, Long> {

    Optional<InventoryStock> findByMedicineIdAndWarehouseIdAndDeletedAtIsNull(
            Long medicineId, Long warehouseId);

    List<InventoryStock> findByMedicineIdAndDeletedAtIsNull(Long medicineId);

    List<InventoryStock> findByWarehouseIdAndDeletedAtIsNull(Long warehouseId);
}
