package com.agency.crm.sales.repository;

import com.agency.crm.sales.entity.QuotationItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface QuotationItemRepository extends JpaRepository<QuotationItem, Long> {

    List<QuotationItem> findByQuotationIdAndDeletedAtIsNullOrderBySortOrderAsc(Long quotationId);

    @Modifying
    @Query("delete from QuotationItem i where i.quotationId = :quotationId")
    void deleteByQuotationId(@Param("quotationId") Long quotationId);
}
