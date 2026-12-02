package com.agency.crm.order.service;

import com.agency.crm.common.config.CrmProperties;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.pdf.PdfService;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.tenant.Tenant;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.common.tenant.TenantService;
import com.agency.crm.common.util.GstCalculator;
import com.agency.crm.common.util.MoneyUtil;
import com.agency.crm.order.dto.OrderDtos.GstSummaryResponse;
import com.agency.crm.order.dto.OrderDtos.HsnSummaryRow;
import com.agency.crm.order.dto.OrderDtos.InvoiceItemResponse;
import com.agency.crm.order.dto.OrderDtos.InvoiceResponse;
import com.agency.crm.order.entity.Order;
import com.agency.crm.order.entity.OrderInvoice;
import com.agency.crm.order.entity.OrderInvoiceItem;
import com.agency.crm.order.entity.OrderItem;
import com.agency.crm.order.repository.OrderInvoiceItemRepository;
import com.agency.crm.order.repository.OrderInvoiceRepository;
import com.agency.crm.order.repository.OrderRepository;
import com.agency.crm.patient.entity.Patient;
import com.agency.crm.patient.entity.PatientAddress;
import com.agency.crm.patient.repository.PatientAddressRepository;
import com.agency.crm.patient.service.PatientService;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.entity.FileUpload;
import com.agency.crm.system.service.AuditService;
import com.agency.crm.system.service.DocumentNumberService;
import com.agency.crm.system.service.FileService;
import com.agency.crm.system.service.SettingsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * GST invoices (blueprint module 14 and 5.13).
 *
 * <p>Guarantees:
 * <ul>
 *   <li>the number is sequential per tenant and financial year with no gaps
 *       (allocated by a Postgres advisory-locked function in the same
 *       transaction as the insert)</li>
 *   <li>one live invoice per order; a reissue needs the first one cancelled</li>
 *   <li>same state gives CGST + SGST, another state gives IGST, and
 *       {@code cgst + sgst} always equals the line's total tax exactly</li>
 *   <li>batch number and expiry print on every line, as a pharmacy bill must</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class InvoiceService {

    private final OrderRepository orderRepository;
    private final OrderInvoiceRepository invoiceRepository;
    private final OrderInvoiceItemRepository invoiceItemRepository;
    private final OrderService orderService;
    private final PatientService patientService;
    private final PatientAddressRepository addressRepository;
    private final com.agency.crm.prescription.repository.PrescriptionRepository prescriptionRepository;
    private final DocumentNumberService documentNumberService;
    private final PdfService pdfService;
    private final FileService fileService;
    private final TenantService tenantService;
    private final SettingsService settingsService;
    private final AuditService auditService;
    private final CrmProperties properties;

    // ------------------------------------------------------------ generate

    @Transactional
    public InvoiceResponse generate(Long orderId) {
        Order order = orderService.requireOrder(orderId);

        if (order.getStatus() == Order.Status.CANCELLED) {
            throw new BusinessRuleException("ORDER_CANCELLED",
                    "An invoice cannot be raised for a cancelled order");
        }
        if (order.isRequiresPrescription() && order.getPrescriptionId() == null) {
            throw new BusinessRuleException("PRESCRIPTION_REQUIRED",
                    "This order has prescription-only medicines but no verified prescription");
        }
        invoiceRepository.findLiveForOrder(orderId).ifPresent(existing -> {
            throw new BusinessRuleException("INVOICE_EXISTS",
                    "Invoice " + existing.getInvoiceNo() + " already exists for this order");
        });

        List<OrderItem> items = orderService.items(orderId);
        if (items.isEmpty()) {
            throw new BusinessRuleException("ORDER_EMPTY", "This order has no items");
        }

        Tenant tenant = tenantService.getById(TenantContext.require());
        Patient patient = patientService.getEntity(order.getPatientId());
        PatientAddress address = order.getAddressId() == null ? null
                : addressRepository.findByIdAndDeletedAtIsNull(order.getAddressId()).orElse(null);

        String sellerStateCode = settingsService.getString("gst.place_of_supply_code",
                properties.getInvoice().getPlaceOfSupplyStateCode());
        String buyerStateCode = address == null ? sellerStateCode : address.getStateCode();
        boolean interstate = GstCalculator.isInterState(sellerStateCode, buyerStateCode);

        LocalDate invoiceDate = LocalDate.now();
        DocumentNumberService.InvoiceNumber number = documentNumberService.nextInvoiceNumber(
                settingsService.getString("invoice.prefix", properties.getInvoice().getPrefix()),
                invoiceDate);

        OrderInvoice invoice = new OrderInvoice();
        invoice.setInvoiceNo(number.number());
        invoice.setFinancialYear(number.financialYear());
        invoice.setSequenceNo(number.sequence());
        invoice.setOrderId(orderId);
        invoice.setPatientId(patient.getId());
        invoice.setInvoiceDate(invoiceDate);
        invoice.setSellerName(tenant.getLegalName() == null ? tenant.getName() : tenant.getLegalName());
        invoice.setSellerGstin(tenant.getGstin());
        invoice.setSellerAddress(buildTenantAddress(tenant));
        invoice.setSellerDrugLicense(tenant.getDrugLicenseNo());
        invoice.setBuyerName(patient.getName());
        invoice.setBuyerAddress(address == null ? null : address.formatted());
        invoice.setPlaceOfSupply(address == null ? tenant.getState() : address.getState());
        invoice.setPlaceOfSupplyCode(buyerStateCode);
        invoice.setInterstate(interstate);
        invoice.setPharmacistId(resolvePharmacist(order));
        invoice.setGeneratedBy(SecurityUtils.currentUserId());

        OrderInvoice savedInvoice = invoiceRepository.save(invoice);

        BigDecimal taxableTotal = BigDecimal.ZERO;
        BigDecimal cgstTotal = BigDecimal.ZERO;
        BigDecimal sgstTotal = BigDecimal.ZERO;
        BigDecimal igstTotal = BigDecimal.ZERO;
        BigDecimal discountTotal = BigDecimal.ZERO;

        List<OrderInvoiceItem> invoiceItems = new ArrayList<>();
        int srNo = 1;

        for (OrderItem item : items) {
            // Recompute the split from the line's own values, so the invoice is
            // internally consistent even if the order was edited.
            GstCalculator.TaxSplit split = GstCalculator.split(item.getTaxableAmount(),
                    item.getGstRate(), interstate);

            OrderInvoiceItem invoiceItem = new OrderInvoiceItem();
            invoiceItem.setInvoiceId(savedInvoice.getId());
            invoiceItem.setOrderItemId(item.getId());
            invoiceItem.setSrNo(srNo++);
            invoiceItem.setDescription(item.getMedicineName());
            invoiceItem.setHsnCode(item.getHsnCode());
            invoiceItem.setBatchNo(item.getBatchNo());
            invoiceItem.setExpiryDate(item.getExpiryDate());
            invoiceItem.setQuantity(item.getQuantity());
            invoiceItem.setUnit(item.getUnit());
            invoiceItem.setMrp(item.getMrp());
            invoiceItem.setRate(item.getUnitPrice());
            invoiceItem.setDiscountAmount(item.getDiscountAmount());
            invoiceItem.setTaxableValue(split.taxableValue());
            invoiceItem.setGstRate(item.getGstRate());
            invoiceItem.setCgstAmount(split.cgst());
            invoiceItem.setSgstAmount(split.sgst());
            invoiceItem.setIgstAmount(split.igst());
            invoiceItem.setLineTotal(split.lineTotal());
            invoiceItems.add(invoiceItem);

            taxableTotal = taxableTotal.add(split.taxableValue());
            cgstTotal = cgstTotal.add(split.cgst());
            sgstTotal = sgstTotal.add(split.sgst());
            igstTotal = igstTotal.add(split.igst());
            discountTotal = discountTotal.add(item.getDiscountAmount());
        }
        invoiceItemRepository.saveAll(invoiceItems);

        BigDecimal orderLevelDiscount = order.getDiscount().add(order.getCouponDiscount());
        BigDecimal beforeRounding = taxableTotal.add(cgstTotal).add(sgstTotal).add(igstTotal)
                .add(order.getDeliveryFee()).subtract(orderLevelDiscount);
        BigDecimal roundOff = MoneyUtil.roundOff(beforeRounding);
        BigDecimal grandTotal = MoneyUtil.scale(beforeRounding.add(roundOff));

        savedInvoice.setTaxableValue(MoneyUtil.scale(taxableTotal));
        savedInvoice.setCgstTotal(MoneyUtil.scale(cgstTotal));
        savedInvoice.setSgstTotal(MoneyUtil.scale(sgstTotal));
        savedInvoice.setIgstTotal(MoneyUtil.scale(igstTotal));
        savedInvoice.setDiscountTotal(MoneyUtil.scale(discountTotal.add(orderLevelDiscount)));
        savedInvoice.setDeliveryFee(order.getDeliveryFee());
        savedInvoice.setRoundOff(roundOff);
        savedInvoice.setGrandTotal(grandTotal);
        savedInvoice.setAmountInWords(MoneyUtil.inWords(grandTotal));
        invoiceRepository.save(savedInvoice);

        auditService.record("OrderInvoice", savedInvoice.getId(), AuditLog.Action.CREATE,
                "Generated invoice %s for order %s, total INR %s".formatted(
                        savedInvoice.getInvoiceNo(), order.getOrderNo(),
                        MoneyUtil.formatIndian(grandTotal)));

        log.info("Invoice {} generated for order {} ({} tax, interstate={})",
                savedInvoice.getInvoiceNo(), order.getOrderNo(),
                MoneyUtil.formatIndian(savedInvoice.totalTax()), interstate);
        return toResponse(savedInvoice, order);
    }

    @Transactional
    public InvoiceResponse cancel(Long invoiceId, String reason) {
        OrderInvoice invoice = requireInvoice(invoiceId);
        if (invoice.getStatus() != OrderInvoice.Status.ISSUED) {
            throw new BusinessRuleException("INVOICE_NOT_ISSUED",
                    "This invoice is already " + invoice.getStatus());
        }
        invoice.setStatus(OrderInvoice.Status.CANCELLED);
        invoice.setCancelledReason(reason);
        OrderInvoice saved = invoiceRepository.save(invoice);

        auditService.record("OrderInvoice", invoiceId, AuditLog.Action.CANCEL,
                "Cancelled invoice " + invoice.getInvoiceNo() + ": " + reason);
        return toResponse(saved, orderService.requireOrder(invoice.getOrderId()));
    }

    // ----------------------------------------------------------------- PDF

    /** Renders the invoice PDF, caches it as a file and returns the bytes. */
    @Transactional
    public byte[] pdf(Long invoiceId) {
        OrderInvoice invoice = requireInvoice(invoiceId);
        Order order = orderService.requireOrder(invoice.getOrderId());
        Patient patient = patientService.getEntity(invoice.getPatientId());
        List<OrderInvoiceItem> items = invoiceItemRepository
                .findByInvoiceIdAndDeletedAtIsNullOrderBySrNoAsc(invoiceId);

        Map<String, Object> model = new LinkedHashMap<>();
        model.put("invoiceNo", invoice.getInvoiceNo());
        model.put("invoiceDate", invoice.getInvoiceDate());
        model.put("orderNo", order.getOrderNo());
        model.put("sellerName", invoice.getSellerName());
        model.put("sellerAddress", invoice.getSellerAddress());
        model.put("sellerGstin", invoice.getSellerGstin());
        model.put("sellerDrugLicense", invoice.getSellerDrugLicense());
        model.put("buyerName", invoice.getBuyerName());
        model.put("buyerAddress", invoice.getBuyerAddress());
        model.put("buyerPhone", patient.getPhone());
        model.put("buyerGstin", invoice.getBuyerGstin());
        model.put("placeOfSupply", invoice.getPlaceOfSupply());
        model.put("interstate", invoice.isInterstate());
        model.put("items", items.stream().map(item -> Map.ofEntries(
                Map.entry("srNo", item.getSrNo()),
                Map.entry("description", item.getDescription()),
                Map.entry("hsnCode", item.getHsnCode() == null ? "-" : item.getHsnCode()),
                Map.entry("batchNo", item.getBatchNo() == null ? "-" : item.getBatchNo()),
                Map.entry("expiryDate", item.getExpiryDate() == null ? "-"
                        : item.getExpiryDate().toString()),
                Map.entry("quantity", item.getQuantity()),
                Map.entry("mrp", MoneyUtil.formatIndian(item.getMrp())),
                Map.entry("rate", MoneyUtil.formatIndian(item.getRate())),
                Map.entry("taxableValue", MoneyUtil.formatIndian(item.getTaxableValue())),
                Map.entry("gstRate", item.getGstRate().stripTrailingZeros().toPlainString()),
                Map.entry("cgst", MoneyUtil.formatIndian(item.getCgstAmount())),
                Map.entry("sgst", MoneyUtil.formatIndian(item.getSgstAmount())),
                Map.entry("igst", MoneyUtil.formatIndian(item.getIgstAmount())),
                Map.entry("lineTotal", MoneyUtil.formatIndian(item.getLineTotal()))
        )).toList());
        model.put("taxableValue", MoneyUtil.formatIndian(invoice.getTaxableValue()));
        model.put("cgstTotal", MoneyUtil.formatIndian(invoice.getCgstTotal()));
        model.put("sgstTotal", MoneyUtil.formatIndian(invoice.getSgstTotal()));
        model.put("igstTotal", MoneyUtil.formatIndian(invoice.getIgstTotal()));
        model.put("discountTotal", MoneyUtil.formatIndian(invoice.getDiscountTotal()));
        model.put("deliveryFee", MoneyUtil.formatIndian(invoice.getDeliveryFee()));
        model.put("roundOff", MoneyUtil.formatIndian(invoice.getRoundOff()));
        model.put("grandTotal", MoneyUtil.formatIndian(invoice.getGrandTotal()));
        model.put("amountInWords", invoice.getAmountInWords());
        model.put("terms", settingsService.getString("invoice.terms", ""));
        model.put("cancelled", invoice.getStatus() == OrderInvoice.Status.CANCELLED);

        byte[] content = pdfService.render("invoice", model);

        if (invoice.getPdfFileId() == null) {
            FileUpload stored = fileService.storeGenerated(content,
                    invoice.getInvoiceNo().replace('/', '-') + ".pdf", "pdf", "application/pdf",
                    FileUpload.Category.INVOICE, "INVOICE", invoice.getId());
            invoice.setPdfFileId(stored.getId());
        }
        invoice.setPrintedCount(invoice.getPrintedCount() + 1);
        invoiceRepository.save(invoice);

        auditService.record("OrderInvoice", invoiceId, AuditLog.Action.DOWNLOAD,
                "Invoice PDF generated for " + invoice.getInvoiceNo());
        return content;
    }

    // ------------------------------------------------------------- queries

    public InvoiceResponse get(Long invoiceId) {
        OrderInvoice invoice = requireInvoice(invoiceId);
        return toResponse(invoice, orderService.requireOrder(invoice.getOrderId()));
    }

    public Optional<InvoiceResponse> forOrder(Long orderId) {
        return invoiceRepository.findLiveForOrder(orderId)
                .map(invoice -> toResponse(invoice, orderService.requireOrder(orderId)));
    }

    /** Sales and invoice register for a date range. */
    public Page<InvoiceResponse> register(LocalDate from, LocalDate to, Pageable pageable) {
        LocalDate start = from == null ? LocalDate.now().withDayOfMonth(1) : from;
        LocalDate end = to == null ? LocalDate.now() : to;
        return invoiceRepository
                .findByInvoiceDateBetweenAndDeletedAtIsNullOrderByInvoiceDateDesc(start, end, pageable)
                .map(invoice -> toResponse(invoice, orderRepository
                        .findByIdAndDeletedAtIsNull(invoice.getOrderId()).orElse(null)));
    }

    /** GST summary with the HSN-wise breakdown the filing needs. */
    public GstSummaryResponse gstSummary(LocalDate from, LocalDate to) {
        LocalDate start = from == null ? LocalDate.now().withDayOfMonth(1) : from;
        LocalDate end = to == null ? LocalDate.now() : to;

        List<Object[]> totals = invoiceRepository.gstSummary(start, end);
        BigDecimal taxable = BigDecimal.ZERO;
        BigDecimal cgst = BigDecimal.ZERO;
        BigDecimal sgst = BigDecimal.ZERO;
        BigDecimal igst = BigDecimal.ZERO;
        BigDecimal grandTotal = BigDecimal.ZERO;
        long count = 0;

        if (!totals.isEmpty()) {
            Object[] row = totals.get(0);
            taxable = toDecimal(row[0]);
            cgst = toDecimal(row[1]);
            sgst = toDecimal(row[2]);
            igst = toDecimal(row[3]);
            grandTotal = toDecimal(row[4]);
            count = ((Number) row[5]).longValue();
        }

        List<HsnSummaryRow> hsnRows = invoiceItemRepository.hsnSummary(start, end).stream()
                .map(row -> new HsnSummaryRow(
                        row[0] == null ? "-" : String.valueOf(row[0]),
                        toDecimal(row[1]),
                        row[6] == null ? 0 : ((Number) row[6]).intValue(),
                        toDecimal(row[2]), toDecimal(row[3]), toDecimal(row[4]), toDecimal(row[5])))
                .toList();

        return new GstSummaryResponse(start, end, count, MoneyUtil.scale(taxable),
                MoneyUtil.scale(cgst), MoneyUtil.scale(sgst), MoneyUtil.scale(igst),
                MoneyUtil.scale(cgst.add(sgst).add(igst)), MoneyUtil.scale(grandTotal), hsnRows);
    }

    public BigDecimal totalForDate(LocalDate date) {
        return invoiceRepository.totalForDate(date);
    }

    public long countForDate(LocalDate date) {
        return invoiceRepository.countByInvoiceDateAndStatusAndDeletedAtIsNull(date,
                OrderInvoice.Status.ISSUED);
    }

    // ------------------------------------------------------------- helpers

    /**
     * The pharmacist who verified the prescription this order was dispensed
     * against. A pharmacy invoice should name who signed off the dispensing.
     */
    private Long resolvePharmacist(Order order) {
        if (order.getPrescriptionId() == null) {
            return null;
        }
        return prescriptionRepository.findByIdAndDeletedAtIsNull(order.getPrescriptionId())
                .map(com.agency.crm.prescription.entity.Prescription::getVerifiedBy)
                .orElse(null);
    }

    private String buildTenantAddress(Tenant tenant) {
        return String.join(", ", java.util.stream.Stream.of(tenant.getAddressLine1(),
                        tenant.getAddressLine2(), tenant.getCity(), tenant.getState(),
                        tenant.getPincode())
                .filter(part -> part != null && !part.isBlank())
                .toList());
    }

    private OrderInvoice requireInvoice(Long id) {
        return invoiceRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Invoice", id));
    }

    private InvoiceResponse toResponse(OrderInvoice invoice, Order order) {
        List<InvoiceItemResponse> items = invoiceItemRepository
                .findByInvoiceIdAndDeletedAtIsNullOrderBySrNoAsc(invoice.getId()).stream()
                .map(item -> new InvoiceItemResponse(item.getSrNo(), item.getDescription(),
                        item.getHsnCode(), item.getBatchNo(), item.getExpiryDate(),
                        item.getQuantity(), item.getUnit(), item.getMrp(), item.getRate(),
                        item.getDiscountAmount(), item.getTaxableValue(), item.getGstRate(),
                        item.getCgstAmount(), item.getSgstAmount(), item.getIgstAmount(),
                        item.getLineTotal()))
                .toList();

        return new InvoiceResponse(invoice.getId(), invoice.getInvoiceNo(),
                invoice.getFinancialYear(), invoice.getSequenceNo(), invoice.getOrderId(),
                order == null ? null : order.getOrderNo(), invoice.getPatientId(),
                invoice.getInvoiceDate(), invoice.getSellerName(), invoice.getSellerGstin(),
                invoice.getSellerAddress(), invoice.getSellerDrugLicense(), invoice.getBuyerName(),
                invoice.getBuyerGstin(), invoice.getBuyerAddress(), invoice.getPlaceOfSupply(),
                invoice.isInterstate(), invoice.getTaxableValue(), invoice.getCgstTotal(),
                invoice.getSgstTotal(), invoice.getIgstTotal(), invoice.getDiscountTotal(),
                invoice.getDeliveryFee(), invoice.getRoundOff(), invoice.getGrandTotal(),
                invoice.getAmountInWords(), invoice.getStatus().name(), invoice.getPdfFileId(),
                items);
    }

    private BigDecimal toDecimal(Object value) {
        if (value == null) {
            return BigDecimal.ZERO;
        }
        return value instanceof BigDecimal decimal ? decimal
                : BigDecimal.valueOf(((Number) value).doubleValue());
    }
}
