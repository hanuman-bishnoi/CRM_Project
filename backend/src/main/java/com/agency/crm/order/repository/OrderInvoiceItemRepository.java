package com.agency.crm.order.repository;

import com.agency.crm.order.entity.OrderInvoice;
import com.agency.crm.order.entity.OrderInvoiceItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface OrderInvoiceItemRepository extends JpaRepository<OrderInvoiceItem, Long> {

    List<OrderInvoiceItem> findByInvoiceIdAndDeletedAtIsNullOrderBySrNoAsc(Long invoiceId);

    /**
     * HSN-wise GST summary for the GSTR filing worksheet. Rows are
     * [hsnCode, gstRate, taxableValue, cgst, sgst, igst, quantity].
     */
    @Query("""
           select i.hsnCode, i.gstRate, coalesce(sum(i.taxableValue), 0),
                  coalesce(sum(i.cgstAmount), 0), coalesce(sum(i.sgstAmount), 0),
                  coalesce(sum(i.igstAmount), 0), coalesce(sum(i.quantity), 0)
           from OrderInvoiceItem i
           where i.deletedAt is null
             and i.invoiceId in (select inv.id from OrderInvoice inv
                                 where inv.invoiceDate between :from and :to
                                   and inv.deletedAt is null
                                   and inv.status = :issued)
           group by i.hsnCode, i.gstRate
           """)
    List<Object[]> hsnSummary(@Param("from") LocalDate from,
                              @Param("to") LocalDate to,
                              @Param("issued") OrderInvoice.Status issued);

    default List<Object[]> hsnSummary(LocalDate from, LocalDate to) {
        return hsnSummary(from, to, OrderInvoice.Status.ISSUED);
    }
}
