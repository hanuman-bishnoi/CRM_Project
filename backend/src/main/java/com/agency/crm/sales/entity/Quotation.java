package com.agency.crm.sales.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "quotations")
@Getter
@Setter
public class Quotation extends TenantEntity {

    public enum Status { DRAFT, SENT, ACCEPTED, REJECTED, EXPIRED, REVISED }

    @Column(name = "quotation_no", nullable = false, length = 40)
    private String quotationNo;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(name = "deal_id")
    private Long dealId;

    @Column(name = "owner_id", nullable = false)
    private Long ownerId;

    @Column(name = "branch_id")
    private Long branchId;

    @Column(name = "quote_date", nullable = false)
    private LocalDate quoteDate = LocalDate.now();

    @Column(name = "valid_till")
    private LocalDate validTill;

    @Column(name = "subtotal", nullable = false, precision = 14, scale = 2)
    private BigDecimal subtotal = BigDecimal.ZERO;

    @Column(name = "discount_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal discountAmount = BigDecimal.ZERO;

    @Column(name = "tax_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal taxAmount = BigDecimal.ZERO;

    @Column(name = "total", nullable = false, precision = 14, scale = 2)
    private BigDecimal total = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.DRAFT;

    @Column(name = "terms", columnDefinition = "text")
    private String terms;

    @Column(name = "notes", columnDefinition = "text")
    private String notes;

    @Column(name = "pdf_file_id")
    private Long pdfFileId;

    @Column(name = "sent_at")
    private Instant sentAt;

    public boolean isEditable() {
        return status == Status.DRAFT || status == Status.REVISED;
    }

    public boolean isExpired() {
        return validTill != null && validTill.isBefore(LocalDate.now());
    }
}
