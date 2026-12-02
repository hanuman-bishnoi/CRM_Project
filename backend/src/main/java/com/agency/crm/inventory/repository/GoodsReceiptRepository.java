package com.agency.crm.inventory.repository;

import com.agency.crm.inventory.entity.GoodsReceipt;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface GoodsReceiptRepository extends JpaRepository<GoodsReceipt, Long> {

    Optional<GoodsReceipt> findByIdAndDeletedAtIsNull(Long id);

    Optional<GoodsReceipt> findByGrnNoAndDeletedAtIsNull(String grnNo);

    Page<GoodsReceipt> findByDeletedAtIsNullOrderByReceivedOnDesc(Pageable pageable);

    List<GoodsReceipt> findByPurchaseOrderIdAndDeletedAtIsNull(Long purchaseOrderId);

    long countByReceivedOnAndDeletedAtIsNull(LocalDate receivedOn);

    boolean existsByGrnNoAndDeletedAtIsNull(String grnNo);
}
