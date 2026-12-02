package com.agency.crm.inventory.repository;

import com.agency.crm.inventory.entity.StockSummaryView;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * Reads the {@code v_stock_summary} view.
 *
 * <p>A view is outside Hibernate's tenant discriminator, so every query here
 * takes {@code tenantId} explicitly and filters on it.
 */
public interface StockSummaryRepository extends JpaRepository<StockSummaryView, Long> {

    @Query("select s from StockSummaryView s where s.tenantId = :tenantId and s.medicineId = :medicineId")
    Optional<StockSummaryView> findOne(@Param("tenantId") Long tenantId,
                                       @Param("medicineId") Long medicineId);

    @Query("""
           select s from StockSummaryView s
           where s.tenantId = :tenantId
             and (:categoryId is null or s.categoryId = :categoryId)
             and (:stockStatus is null or s.stockStatus = :stockStatus)
             and (:term is null or lower(s.brandName) like lower(concat('%', :term, '%'))
                  or lower(s.sku) like lower(concat('%', :term, '%')))
           """)
    Page<StockSummaryView> search(@Param("tenantId") Long tenantId,
                                  @Param("term") String term,
                                  @Param("categoryId") Long categoryId,
                                  @Param("stockStatus") String stockStatus,
                                  Pageable pageable);

    @Query("""
           select s from StockSummaryView s
           where s.tenantId = :tenantId and s.stockStatus in ('LOW', 'OUT_OF_STOCK')
           order by s.totalAvailable asc
           """)
    List<StockSummaryView> findLowStock(@Param("tenantId") Long tenantId);

    @Query("""
           select s from StockSummaryView s
           where s.tenantId = :tenantId and (s.qtyExpiring30d > 0 or s.qtyExpiring60d > 0
                 or s.qtyExpiring90d > 0)
           order by s.earliestExpiry asc
           """)
    List<StockSummaryView> findNearExpiry(@Param("tenantId") Long tenantId);

    @Query("select coalesce(sum(s.stockValueAtCost), 0) from StockSummaryView s where s.tenantId = :tenantId")
    BigDecimal totalStockValue(@Param("tenantId") Long tenantId);

    @Query("""
           select count(s) from StockSummaryView s
           where s.tenantId = :tenantId and s.stockStatus = :status
           """)
    long countByStatus(@Param("tenantId") Long tenantId, @Param("status") String status);
}
