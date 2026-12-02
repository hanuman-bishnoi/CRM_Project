package com.agency.crm.inventory.repository;

import com.agency.crm.inventory.entity.MedicineBatch;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface MedicineBatchRepository extends JpaRepository<MedicineBatch, Long> {

    Optional<MedicineBatch> findByIdAndDeletedAtIsNull(Long id);

    Optional<MedicineBatch> findByMedicineIdAndBatchNoAndWarehouseIdAndDeletedAtIsNull(
            Long medicineId, String batchNo, Long warehouseId);

    List<MedicineBatch> findByMedicineIdAndDeletedAtIsNullOrderByExpiryDateAsc(Long medicineId);

    /**
     * FEFO candidates with a write lock, so two orders cannot allocate the same
     * last unit. {@code SELECT ... FOR UPDATE} is exactly what blueprint 5.13
     * asks for to prevent overselling.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
           select b from MedicineBatch b
           where b.deletedAt is null
             and b.medicineId = :medicineId
             and b.status = :active
             and b.expiryDate > :today
             and b.qtyAvailable > b.qtyReserved
             and (:warehouseId is null or b.warehouseId = :warehouseId)
           order by b.expiryDate asc, b.id asc
           """)
    List<MedicineBatch> findAllocatableForUpdate(@Param("medicineId") Long medicineId,
                                                  @Param("warehouseId") Long warehouseId,
                                                  @Param("today") LocalDate today,
                                                  @Param("active") MedicineBatch.Status active);

    default List<MedicineBatch> findFefoForUpdate(Long medicineId, Long warehouseId) {
        return findAllocatableForUpdate(medicineId, warehouseId, LocalDate.now(),
                MedicineBatch.Status.ACTIVE);
    }

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from MedicineBatch b where b.id = :id and b.deletedAt is null")
    Optional<MedicineBatch> findByIdForUpdate(@Param("id") Long id);

    /** Near-expiry report, bucketed by the caller. */
    @Query("""
           select b from MedicineBatch b
           where b.deletedAt is null and b.status = :active
             and b.qtyAvailable > 0
             and b.expiryDate between :from and :to
           order by b.expiryDate asc
           """)
    Page<MedicineBatch> findExpiringBetween(@Param("from") LocalDate from,
                                            @Param("to") LocalDate to,
                                            @Param("active") MedicineBatch.Status active,
                                            Pageable pageable);

    default Page<MedicineBatch> findExpiringBetween(LocalDate from, LocalDate to, Pageable pageable) {
        return findExpiringBetween(from, to, MedicineBatch.Status.ACTIVE, pageable);
    }

    /** Batches that have passed their expiry date but are still marked ACTIVE. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
           select b from MedicineBatch b
           where b.deletedAt is null and b.status = :active and b.expiryDate <= :today
           order by b.expiryDate, b.id
           """)
    List<MedicineBatch> findNewlyExpired(@Param("today") LocalDate today,
                                         @Param("active") MedicineBatch.Status active);

    default List<MedicineBatch> findNewlyExpired(LocalDate today) {
        return findNewlyExpired(today, MedicineBatch.Status.ACTIVE);
    }

    List<MedicineBatch> findByWarehouseIdAndDeletedAtIsNull(Long warehouseId);

    List<MedicineBatch> findByGoodsReceiptIdAndDeletedAtIsNull(Long goodsReceiptId);

    List<MedicineBatch> findByStatusAndDeletedAtIsNull(MedicineBatch.Status status);

    @Query("""
           select coalesce(sum(b.qtyAvailable), 0) from MedicineBatch b
           where b.deletedAt is null and b.medicineId = :medicineId and b.status = :active
             and b.expiryDate > :today
           """)
    int totalAvailable(@Param("medicineId") Long medicineId,
                       @Param("today") LocalDate today,
                       @Param("active") MedicineBatch.Status active);

    default int totalAvailable(Long medicineId) {
        return totalAvailable(medicineId, LocalDate.now(), MedicineBatch.Status.ACTIVE);
    }

    @Query("""
           select coalesce(sum(b.qtyAvailable * b.purchaseRate), 0) from MedicineBatch b
           where b.deletedAt is null and b.status = :active
           """)
    java.math.BigDecimal totalStockValue(@Param("active") MedicineBatch.Status active);

    default java.math.BigDecimal totalStockValue() {
        return totalStockValue(MedicineBatch.Status.ACTIVE);
    }
}
