package com.agency.crm.order.repository;

import com.agency.crm.order.entity.OrderInvoice;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface OrderInvoiceRepository extends JpaRepository<OrderInvoice, Long> {

    Optional<OrderInvoice> findByIdAndDeletedAtIsNull(Long id);

    Optional<OrderInvoice> findByInvoiceNoAndDeletedAtIsNull(String invoiceNo);

    /** One live invoice per order; a cancelled one does not block a reissue. */
    Optional<OrderInvoice> findByOrderIdAndStatusAndDeletedAtIsNull(
            Long orderId, OrderInvoice.Status status);

    default Optional<OrderInvoice> findLiveForOrder(Long orderId) {
        return findByOrderIdAndStatusAndDeletedAtIsNull(orderId, OrderInvoice.Status.ISSUED);
    }

    Page<OrderInvoice> findByInvoiceDateBetweenAndDeletedAtIsNullOrderByInvoiceDateDesc(
            LocalDate from, LocalDate to, Pageable pageable);

    List<OrderInvoice> findByInvoiceDateBetweenAndDeletedAtIsNull(LocalDate from, LocalDate to);

    /** GST summary: taxable value and tax totals for a period. */
    @Query("""
           select coalesce(sum(i.taxableValue), 0), coalesce(sum(i.cgstTotal), 0),
                  coalesce(sum(i.sgstTotal), 0), coalesce(sum(i.igstTotal), 0),
                  coalesce(sum(i.grandTotal), 0), count(i)
           from OrderInvoice i
           where i.deletedAt is null and i.status = :issued
             and i.invoiceDate between :from and :to
           """)
    List<Object[]> gstSummary(@Param("from") LocalDate from,
                              @Param("to") LocalDate to,
                              @Param("issued") OrderInvoice.Status issued);

    default List<Object[]> gstSummary(LocalDate from, LocalDate to) {
        return gstSummary(from, to, OrderInvoice.Status.ISSUED);
    }

    @Query("""
           select coalesce(max(i.sequenceNo), 0) from OrderInvoice i
           where i.financialYear = :financialYear
           """)
    long maxSequence(@Param("financialYear") String financialYear);

    @Query("""
           select coalesce(sum(i.grandTotal), 0) from OrderInvoice i
           where i.deletedAt is null and i.status = :issued and i.invoiceDate = :date
           """)
    BigDecimal totalForDate(@Param("date") LocalDate date,
                            @Param("issued") OrderInvoice.Status issued);

    default BigDecimal totalForDate(LocalDate date) {
        return totalForDate(date, OrderInvoice.Status.ISSUED);
    }

    long countByInvoiceDateAndStatusAndDeletedAtIsNull(LocalDate date, OrderInvoice.Status status);
}
