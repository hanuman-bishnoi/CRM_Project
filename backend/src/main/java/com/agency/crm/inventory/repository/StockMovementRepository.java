package com.agency.crm.inventory.repository;

import com.agency.crm.inventory.entity.StockMovement;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface StockMovementRepository extends JpaRepository<StockMovement, Long> {

    Page<StockMovement> findByMedicineIdAndDeletedAtIsNullOrderByMovedAtDesc(
            Long medicineId, Pageable pageable);

    Page<StockMovement> findByBatchIdAndDeletedAtIsNullOrderByMovedAtDesc(
            Long batchId, Pageable pageable);

    List<StockMovement> findByRefTypeAndRefIdAndDeletedAtIsNull(String refType, Long refId);

    @Query("""
           select m from StockMovement m
           where m.deletedAt is null
             and (:medicineId is null or m.medicineId = :medicineId)
             and (:warehouseId is null or m.warehouseId = :warehouseId)
             and (:movementType is null or m.movementType = :movementType)
             and m.movedAt between :from and :to
           order by m.movedAt desc
           """)
    Page<StockMovement> search(@Param("medicineId") Long medicineId,
                               @Param("warehouseId") Long warehouseId,
                               @Param("movementType") StockMovement.MovementType movementType,
                               @Param("from") Instant from,
                               @Param("to") Instant to,
                               Pageable pageable);
}
