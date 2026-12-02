package com.agency.crm.inventory.repository;

import com.agency.crm.inventory.entity.PurchaseOrder;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, Long> {

    Optional<PurchaseOrder> findByIdAndDeletedAtIsNull(Long id);

    Optional<PurchaseOrder> findByPoNoAndDeletedAtIsNull(String poNo);

    Page<PurchaseOrder> findByDeletedAtIsNullOrderByPoDateDesc(Pageable pageable);

    List<PurchaseOrder> findByStatusAndDeletedAtIsNull(PurchaseOrder.Status status);

    @Query("""
           select po from PurchaseOrder po
           where po.deletedAt is null
             and (:supplierId is null or po.supplierId = :supplierId)
             and (:status is null or po.status = :status)
           order by po.poDate desc
           """)
    Page<PurchaseOrder> search(@Param("supplierId") Long supplierId,
                               @Param("status") PurchaseOrder.Status status,
                               Pageable pageable);

    long countByStatusAndDeletedAtIsNull(PurchaseOrder.Status status);
}
