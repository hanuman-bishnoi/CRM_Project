package com.agency.crm.order.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * A GST invoice. The number is sequential per tenant and financial year with no
 * gaps (blueprint 5.13), and the CGST/SGST vs IGST split is decided by the place
 * of supply.
 */
@Entity
@Table(name = "order_invoices")
@Getter
@Setter
public class OrderInvoice extends TenantEntity {

    public enum Status { ISSUED, CANCELLED, CREDIT_NOTED }

    @Column(name = "invoice_no", nullable = false, length = 40)
    private String invoiceNo;

    /** e.g. "26-27" for 1 Apr 2026 to 31 Mar 2027. */
    @Column(name = "financial_year", nullable = false, length = 7)
    private String financialYear;

    @Column(name = "sequence_no", nullable = false)
    private long sequenceNo;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Column(name = "invoice_date", nullable = false)
    private LocalDate invoiceDate = LocalDate.now();

    @Column(name = "seller_gstin", length = 15)
    private String sellerGstin;

    @Column(name = "seller_name", length = 200)
    private String sellerName;

    @Column(name = "seller_address", length = 400)
    private String sellerAddress;

    @Column(name = "seller_drug_license", length = 60)
    private String sellerDrugLicense;

    @Column(name = "buyer_name", nullable = false, length = 150)
    private String buyerName;

    @Column(name = "buyer_gstin", length = 15)
    private String buyerGstin;

    @Column(name = "buyer_address", length = 400)
    private String buyerAddress;

    @Column(name = "place_of_supply", length = 80)
    private String placeOfSupply;

    @Column(name = "place_of_supply_code", length = 2)
    private String placeOfSupplyCode;

    @Column(name = "is_interstate", nullable = false)
    private boolean interstate = false;

    @Column(name = "taxable_value", nullable = false, precision = 14, scale = 2)
    private BigDecimal taxableValue = BigDecimal.ZERO;

    @Column(name = "cgst_total", nullable = false, precision = 14, scale = 2)
    private BigDecimal cgstTotal = BigDecimal.ZERO;

    @Column(name = "sgst_total", nullable = false, precision = 14, scale = 2)
    private BigDecimal sgstTotal = BigDecimal.ZERO;

    @Column(name = "igst_total", nullable = false, precision = 14, scale = 2)
    private BigDecimal igstTotal = BigDecimal.ZERO;

    @Column(name = "discount_total", nullable = false, precision = 14, scale = 2)
    private BigDecimal discountTotal = BigDecimal.ZERO;

    @Column(name = "delivery_fee", nullable = false, precision = 12, scale = 2)
    private BigDecimal deliveryFee = BigDecimal.ZERO;

    @Column(name = "round_off", nullable = false, precision = 6, scale = 2)
    private BigDecimal roundOff = BigDecimal.ZERO;

    @Column(name = "grand_total", nullable = false, precision = 14, scale = 2)
    private BigDecimal grandTotal = BigDecimal.ZERO;

    @Column(name = "amount_in_words", length = 300)
    private String amountInWords;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.ISSUED;

    @Column(name = "pdf_file_id")
    private Long pdfFileId;

    @Column(name = "printed_count", nullable = false)
    private int printedCount = 0;

    /** The pharmacist who signed off the dispensing. */
    @Column(name = "pharmacist_id")
    private Long pharmacistId;

    @Column(name = "generated_by")
    private Long generatedBy;

    @Column(name = "cancelled_reason", length = 300)
    private String cancelledReason;

    public BigDecimal totalTax() {
        return cgstTotal.add(sgstTotal).add(igstTotal);
    }
}
