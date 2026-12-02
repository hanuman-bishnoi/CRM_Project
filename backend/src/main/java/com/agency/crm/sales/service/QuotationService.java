package com.agency.crm.sales.service;

import com.agency.crm.auth.entity.User;
import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.pdf.PdfService;
import com.agency.crm.common.security.DataScopeResolver;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.tenant.Tenant;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.common.tenant.TenantService;
import com.agency.crm.common.util.GstCalculator;
import com.agency.crm.common.util.MoneyUtil;
import com.agency.crm.sales.dto.SalesDtos.QuotationItemRequest;
import com.agency.crm.sales.dto.SalesDtos.QuotationItemResponse;
import com.agency.crm.sales.dto.SalesDtos.QuotationRequest;
import com.agency.crm.sales.dto.SalesDtos.QuotationResponse;
import com.agency.crm.sales.entity.Customer;
import com.agency.crm.sales.entity.Product;
import com.agency.crm.sales.entity.Quotation;
import com.agency.crm.sales.entity.QuotationItem;
import com.agency.crm.sales.repository.CustomerRepository;
import com.agency.crm.sales.repository.ProductRepository;
import com.agency.crm.sales.repository.QuotationItemRepository;
import com.agency.crm.sales.repository.QuotationRepository;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.entity.FileUpload;
import com.agency.crm.system.service.AuditService;
import com.agency.crm.system.service.DocumentNumberService;
import com.agency.crm.system.service.FileService;
import com.agency.crm.system.service.SettingsService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Quotations with items, tax, discount and PDF (blueprint module 5, SL-12 to SL-14). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class QuotationService {

    private static final int DEFAULT_VALIDITY_DAYS = 15;

    private final QuotationRepository quotationRepository;
    private final QuotationItemRepository itemRepository;
    private final CustomerRepository customerRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final DocumentNumberService documentNumberService;
    private final PdfService pdfService;
    private final FileService fileService;
    private final TenantService tenantService;
    private final SettingsService settingsService;
    private final DataScopeResolver dataScopeResolver;
    private final AuditService auditService;

    public Page<QuotationResponse> search(Quotation.Status status, Pageable pageable) {
        List<Long> owners = dataScopeResolver.visibleUserIds().orElse(null);
        return quotationRepository.search(status, owners, pageable).map(quote -> toResponse(quote, false));
    }

    public QuotationResponse get(Long id) {
        Quotation quotation = requireQuotation(id);
        dataScopeResolver.assertCanAccessOwner(quotation.getOwnerId());
        return toResponse(quotation, true);
    }

    @Transactional
    public QuotationResponse create(QuotationRequest request) {
        Customer customer = customerRepository.findByIdAndDeletedAtIsNull(request.customerId())
                .orElseThrow(() -> new NotFoundException("Customer", request.customerId()));

        LocalDate quoteDate = request.quoteDate() == null ? LocalDate.now() : request.quoteDate();
        LocalDate validTill = request.validTill() == null
                ? quoteDate.plusDays(DEFAULT_VALIDITY_DAYS) : request.validTill();
        if (validTill.isBefore(quoteDate)) {
            throw new BusinessRuleException("INVALID_VALIDITY", "Valid-till cannot be before the quote date");
        }

        Quotation quotation = new Quotation();
        quotation.setQuotationNo(documentNumberService.next("QTN", "QTN"));
        quotation.setCustomerId(customer.getId());
        quotation.setDealId(request.dealId());
        quotation.setOwnerId(SecurityUtils.requireUserId());
        quotation.setBranchId(customer.getBranchId());
        quotation.setQuoteDate(quoteDate);
        quotation.setValidTill(validTill);
        quotation.setDiscountAmount(MoneyUtil.nullSafe(request.discountAmount()));
        quotation.setTerms(request.terms() != null ? request.terms()
                : settingsService.getString("invoice.terms", ""));
        quotation.setNotes(request.notes());
        Quotation saved = quotationRepository.save(quotation);

        List<QuotationItem> items = buildItems(saved, request.items(), customer);
        itemRepository.saveAll(items);
        recalculate(saved, items);
        quotationRepository.save(saved);

        auditService.record("Quotation", saved.getId(), AuditLog.Action.CREATE,
                "Created quotation " + saved.getQuotationNo() + " for " + customer.getName());
        return toResponse(saved, true);
    }

    @Transactional
    public QuotationResponse update(Long id, QuotationRequest request) {
        Quotation quotation = requireQuotation(id);
        dataScopeResolver.assertCanAccessOwner(quotation.getOwnerId());
        if (!quotation.isEditable()) {
            throw new BusinessRuleException("QUOTATION_LOCKED",
                    "A " + quotation.getStatus() + " quotation cannot be edited. Create a revision.");
        }
        Customer customer = customerRepository.findByIdAndDeletedAtIsNull(request.customerId())
                .orElseThrow(() -> new NotFoundException("Customer", request.customerId()));

        quotation.setCustomerId(customer.getId());
        quotation.setDealId(request.dealId());
        if (request.quoteDate() != null) {
            quotation.setQuoteDate(request.quoteDate());
        }
        quotation.setValidTill(request.validTill() == null ? quotation.getValidTill() : request.validTill());
        quotation.setDiscountAmount(MoneyUtil.nullSafe(request.discountAmount()));
        quotation.setTerms(request.terms());
        quotation.setNotes(request.notes());

        itemRepository.deleteByQuotationId(id);
        List<QuotationItem> items = buildItems(quotation, request.items(), customer);
        itemRepository.saveAll(items);
        recalculate(quotation, items);
        return toResponse(quotationRepository.save(quotation), true);
    }

    @Transactional
    public QuotationResponse send(Long id) {
        Quotation quotation = requireQuotation(id);
        dataScopeResolver.assertCanAccessOwner(quotation.getOwnerId());
        if (quotation.getStatus() != Quotation.Status.DRAFT
                && quotation.getStatus() != Quotation.Status.REVISED) {
            throw new BusinessRuleException("QUOTATION_NOT_DRAFT",
                    "Only a draft quotation can be sent");
        }
        if (quotation.isExpired()) {
            throw new BusinessRuleException("QUOTATION_EXPIRED",
                    "This quotation is past its validity date. Extend it first.");
        }
        quotation.setStatus(Quotation.Status.SENT);
        quotation.setSentAt(Instant.now());
        Quotation saved = quotationRepository.save(quotation);
        auditService.record("Quotation", id, AuditLog.Action.STATUS_CHANGE,
                "Marked " + quotation.getQuotationNo() + " as sent");
        return toResponse(saved, true);
    }

    @Transactional
    public QuotationResponse decide(Long id, boolean accepted, String reason) {
        Quotation quotation = requireQuotation(id);
        dataScopeResolver.assertCanAccessOwner(quotation.getOwnerId());
        if (quotation.getStatus() != Quotation.Status.SENT) {
            throw new BusinessRuleException("QUOTATION_NOT_SENT",
                    "Only a sent quotation can be accepted or rejected");
        }
        quotation.setStatus(accepted ? Quotation.Status.ACCEPTED : Quotation.Status.REJECTED);
        if (!accepted && reason != null) {
            quotation.setNotes((quotation.getNotes() == null ? "" : quotation.getNotes() + "\n")
                    + "Rejected: " + reason);
        }
        Quotation saved = quotationRepository.save(quotation);
        auditService.record("Quotation", id, accepted ? AuditLog.Action.APPROVE : AuditLog.Action.REJECT,
                quotation.getQuotationNo() + (accepted ? " accepted" : " rejected"));
        return toResponse(saved, true);
    }

    /** Copies a sent quotation into a new editable one and marks the old as revised. */
    @Transactional
    public QuotationResponse revise(Long id) {
        Quotation original = requireQuotation(id);
        dataScopeResolver.assertCanAccessOwner(original.getOwnerId());

        Quotation copy = new Quotation();
        copy.setQuotationNo(documentNumberService.next("QTN", "QTN"));
        copy.setCustomerId(original.getCustomerId());
        copy.setDealId(original.getDealId());
        copy.setOwnerId(SecurityUtils.requireUserId());
        copy.setBranchId(original.getBranchId());
        copy.setQuoteDate(LocalDate.now());
        copy.setValidTill(LocalDate.now().plusDays(DEFAULT_VALIDITY_DAYS));
        copy.setDiscountAmount(original.getDiscountAmount());
        copy.setTerms(original.getTerms());
        copy.setNotes("Revision of " + original.getQuotationNo());
        copy.setStatus(Quotation.Status.DRAFT);
        Quotation savedCopy = quotationRepository.save(copy);

        List<QuotationItem> copiedItems = new ArrayList<>();
        for (QuotationItem item : itemRepository
                .findByQuotationIdAndDeletedAtIsNullOrderBySortOrderAsc(id)) {
            QuotationItem clone = new QuotationItem();
            clone.setQuotationId(savedCopy.getId());
            clone.setProductId(item.getProductId());
            clone.setDescription(item.getDescription());
            clone.setHsnSac(item.getHsnSac());
            clone.setQuantity(item.getQuantity());
            clone.setUnit(item.getUnit());
            clone.setUnitPrice(item.getUnitPrice());
            clone.setDiscountPercent(item.getDiscountPercent());
            clone.setDiscountAmount(item.getDiscountAmount());
            clone.setGstRate(item.getGstRate());
            clone.setTaxAmount(item.getTaxAmount());
            clone.setLineTotal(item.getLineTotal());
            clone.setSortOrder(item.getSortOrder());
            copiedItems.add(clone);
        }
        itemRepository.saveAll(copiedItems);
        recalculate(savedCopy, copiedItems);
        quotationRepository.save(savedCopy);

        original.setStatus(Quotation.Status.REVISED);
        quotationRepository.save(original);
        return toResponse(savedCopy, true);
    }

    @Transactional
    public void softDelete(Long id) {
        Quotation quotation = requireQuotation(id);
        dataScopeResolver.assertCanAccessOwner(quotation.getOwnerId());
        if (quotation.getStatus() == Quotation.Status.ACCEPTED) {
            throw new BusinessRuleException("QUOTATION_ACCEPTED", "An accepted quotation cannot be deleted");
        }
        quotation.softDelete();
        quotationRepository.save(quotation);
    }

    /** Nightly job: sent quotations past their validity become EXPIRED. */
    @Transactional
    public int expireOverdue() {
        return quotationRepository.expireOverdue(LocalDate.now());
    }

    // ------------------------------------------------------------------ PDF

    @Transactional
    public byte[] pdf(Long id) {
        Quotation quotation = requireQuotation(id);
        dataScopeResolver.assertCanAccessOwner(quotation.getOwnerId());
        Customer customer = customerRepository.findByIdAndDeletedAtIsNull(quotation.getCustomerId())
                .orElseThrow(() -> new NotFoundException("Customer", quotation.getCustomerId()));
        Tenant tenant = tenantService.getById(TenantContext.require());

        List<Map<String, Object>> lines = new ArrayList<>();
        int srNo = 1;
        for (QuotationItem item : itemRepository
                .findByQuotationIdAndDeletedAtIsNullOrderBySortOrderAsc(id)) {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("srNo", srNo++);
            line.put("description", item.getDescription());
            line.put("hsnSac", item.getHsnSac() == null ? "-" : item.getHsnSac());
            line.put("quantity", item.getQuantity().stripTrailingZeros().toPlainString());
            line.put("unit", item.getUnit());
            line.put("unitPrice", MoneyUtil.formatIndian(item.getUnitPrice()));
            line.put("discountPercent", item.getDiscountPercent().stripTrailingZeros().toPlainString());
            line.put("gstRate", item.getGstRate().stripTrailingZeros().toPlainString());
            line.put("taxAmount", MoneyUtil.formatIndian(item.getTaxAmount()));
            line.put("lineTotal", MoneyUtil.formatIndian(item.getLineTotal()));
            lines.add(line);
        }

        Map<String, Object> model = new LinkedHashMap<>();
        model.put("quotationNo", quotation.getQuotationNo());
        model.put("quoteDate", quotation.getQuoteDate());
        model.put("validTill", quotation.getValidTill());
        model.put("sellerName", tenant.getLegalName() == null ? tenant.getName() : tenant.getLegalName());
        model.put("sellerGstin", tenant.getGstin());
        model.put("sellerAddress", String.join(", ", java.util.stream.Stream.of(tenant.getAddressLine1(),
                tenant.getCity(), tenant.getState(), tenant.getPincode())
                .filter(part -> part != null && !part.isBlank()).toList()));
        model.put("customerName", customer.getName());
        model.put("customerGstin", customer.getGstin());
        model.put("customerAddress", customer.getBillingAddress());
        model.put("customerPhone", customer.getPhone());
        model.put("items", lines);
        model.put("subtotal", MoneyUtil.formatIndian(quotation.getSubtotal()));
        model.put("discount", MoneyUtil.formatIndian(quotation.getDiscountAmount()));
        model.put("tax", MoneyUtil.formatIndian(quotation.getTaxAmount()));
        model.put("total", MoneyUtil.formatIndian(quotation.getTotal()));
        model.put("totalWords", MoneyUtil.inWords(quotation.getTotal()));
        model.put("terms", quotation.getTerms());
        model.put("preparedBy", userName(quotation.getOwnerId()));

        byte[] content = pdfService.render("quotation", model);
        FileUpload stored = fileService.storeGenerated(content,
                quotation.getQuotationNo() + ".pdf", "pdf", "application/pdf",
                FileUpload.Category.QUOTATION, "QUOTATION", id);
        quotation.setPdfFileId(stored.getId());
        quotationRepository.save(quotation);
        return content;
    }

    // -------------------------------------------------------------- helpers

    private List<QuotationItem> buildItems(Quotation quotation, List<QuotationItemRequest> requests,
                                           Customer customer) {
        String sellerState = settingsService.getString("gst.place_of_supply_code", "27");
        boolean interstate = GstCalculator.isInterState(sellerState, customer.getStateCode());

        List<QuotationItem> items = new ArrayList<>();
        int order = 1;
        for (QuotationItemRequest request : requests) {
            if (request.quantity() == null || request.quantity().signum() <= 0) {
                throw new BusinessRuleException("INVALID_QUANTITY", "Quantity must be more than zero");
            }
            Product product = request.productId() == null ? null
                    : productRepository.findByIdAndDeletedAtIsNull(request.productId())
                            .orElseThrow(() -> new NotFoundException("Product", request.productId()));

            BigDecimal gstRate = request.gstRate() != null ? request.gstRate()
                    : product == null ? BigDecimal.ZERO : product.getGstRate();
            BigDecimal taxable = GstCalculator.taxableValue(request.quantity(), request.unitPrice(),
                    request.discountPercent(), BigDecimal.ZERO);
            GstCalculator.TaxSplit split = GstCalculator.split(taxable, gstRate, interstate);
            BigDecimal gross = request.quantity().multiply(request.unitPrice());

            QuotationItem item = new QuotationItem();
            item.setQuotationId(quotation.getId());
            item.setProductId(request.productId());
            item.setDescription(request.description().trim());
            item.setHsnSac(request.hsnSac() != null ? request.hsnSac()
                    : product == null ? null : product.getHsnSac());
            item.setQuantity(request.quantity());
            item.setUnit(request.unit() != null ? request.unit()
                    : product == null ? "NOS" : product.getUnit());
            item.setUnitPrice(MoneyUtil.scale(request.unitPrice()));
            item.setDiscountPercent(MoneyUtil.nullSafe(request.discountPercent()));
            item.setDiscountAmount(MoneyUtil.scale(gross.subtract(taxable)));
            item.setGstRate(gstRate);
            item.setTaxAmount(split.totalTax());
            item.setLineTotal(split.lineTotal());
            item.setSortOrder(order++);
            items.add(item);
        }
        return items;
    }

    private void recalculate(Quotation quotation, List<QuotationItem> items) {
        BigDecimal subtotal = items.stream().map(item -> item.getLineTotal().subtract(item.getTaxAmount()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal tax = items.stream().map(QuotationItem::getTaxAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal total = subtotal.add(tax).subtract(quotation.getDiscountAmount());
        if (total.signum() < 0) {
            throw new BusinessRuleException("DISCOUNT_TOO_HIGH", "The discount is more than the quote value");
        }
        quotation.setSubtotal(MoneyUtil.scale(subtotal));
        quotation.setTaxAmount(MoneyUtil.scale(tax));
        quotation.setTotal(MoneyUtil.scale(total));
    }

    private Quotation requireQuotation(Long id) {
        return quotationRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Quotation", id));
    }

    private QuotationResponse toResponse(Quotation quotation, boolean withItems) {
        String customerName = customerRepository.findByIdAndDeletedAtIsNull(quotation.getCustomerId())
                .map(Customer::getName).orElse(null);
        List<QuotationItemResponse> items = !withItems ? List.of()
                : itemRepository.findByQuotationIdAndDeletedAtIsNullOrderBySortOrderAsc(quotation.getId())
                        .stream()
                        .map(item -> new QuotationItemResponse(item.getId(), item.getProductId(),
                                item.getDescription(), item.getHsnSac(), item.getQuantity(),
                                item.getUnit(), item.getUnitPrice(), item.getDiscountPercent(),
                                item.getDiscountAmount(), item.getGstRate(), item.getTaxAmount(),
                                item.getLineTotal()))
                        .toList();
        return new QuotationResponse(quotation.getId(), quotation.getQuotationNo(),
                quotation.getCustomerId(), customerName, quotation.getDealId(), quotation.getOwnerId(),
                userName(quotation.getOwnerId()), quotation.getQuoteDate(), quotation.getValidTill(),
                quotation.getSubtotal(), quotation.getDiscountAmount(), quotation.getTaxAmount(),
                quotation.getTotal(), quotation.getStatus().name(), quotation.getTerms(),
                quotation.getNotes(), quotation.getPdfFileId(), quotation.getSentAt(), items);
    }

    private String userName(Long userId) {
        return userId == null ? null
                : userRepository.findByIdAndDeletedAtIsNull(userId).map(User::getName).orElse(null);
    }
}
