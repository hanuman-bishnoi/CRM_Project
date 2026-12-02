package com.agency.crm.system.service;

import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.common.util.FinancialYear;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

/**
 * Gap-free document numbers (orders, GRNs, shipments, tickets and GST
 * invoices).
 *
 * <p>Both helpers call Postgres functions that take a transaction-level
 * advisory lock, so two concurrent requests cannot take the same number and no
 * number is skipped — which is what the blueprint requires for invoices.
 */
@Service
@RequiredArgsConstructor
public class DocumentNumberService {

    private final EntityManager entityManager;

    /**
     * Next number for a document series, e.g. {@code next("ORD", "ORD")} gives
     * {@code ORD000042}.
     */
    @Transactional
    public String next(String key, String prefix) {
        Long tenantId = TenantContext.require();
        Query query = entityManager.createNativeQuery("select next_doc_number(:tenantId, :key)");
        query.setParameter("tenantId", tenantId);
        query.setParameter("key", key);
        long sequence = ((Number) query.getSingleResult()).longValue();
        return "%s%06d".formatted(prefix, sequence);
    }

    /** Raw sequence value, when the caller formats the number itself. */
    @Transactional
    public long nextSequence(String key) {
        Long tenantId = TenantContext.require();
        Query query = entityManager.createNativeQuery("select next_doc_number(:tenantId, :key)");
        query.setParameter("tenantId", tenantId);
        query.setParameter("key", key);
        return ((Number) query.getSingleResult()).longValue();
    }

    /**
     * Next GST invoice number for the financial year of {@code invoiceDate},
     * e.g. {@code INV/26-27/000123}.
     */
    @Transactional
    public InvoiceNumber nextInvoiceNumber(String prefix, LocalDate invoiceDate) {
        Long tenantId = TenantContext.require();
        String financialYear = FinancialYear.code(invoiceDate);

        Query query = entityManager.createNativeQuery(
                "select next_invoice_sequence(:tenantId, :fy)");
        query.setParameter("tenantId", tenantId);
        query.setParameter("fy", financialYear);
        long sequence = ((Number) query.getSingleResult()).longValue();

        return new InvoiceNumber(FinancialYear.invoiceNumber(prefix, financialYear, sequence),
                financialYear, sequence);
    }

    public record InvoiceNumber(String number, String financialYear, long sequence) {
    }
}
