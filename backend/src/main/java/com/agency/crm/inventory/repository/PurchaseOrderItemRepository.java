package com.agency.crm.inventory.repository;

import com.agency.crm.inventory.entity.PurchaseOrderItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PurchaseOrderItemRepository extends JpaRepository<PurchaseOrderItem, Long> {

    List<PurchaseOrderItem> findByPurchaseOrderIdAndDeletedAtIsNull(Long purchaseOrderId);

    Optional<PurchaseOrderItem> findByPurchaseOrderIdAndMedicineIdAndDeletedAtIsNull(
            Long purchaseOrderId, Long medicineId);

    @Modifying
    @Query("delete from PurchaseOrderItem i where i.purchaseOrderId = :purchaseOrderId")
    void deleteByPurchaseOrderId(@Param("purchaseOrderId") Long purchaseOrderId);
}
