package com.agency.crm.order.service;

import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.DuplicateException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.inventory.repository.MedicineCategoryRepository;
import com.agency.crm.inventory.repository.MedicineRepository;
import com.agency.crm.order.dto.CouponRequest;
import com.agency.crm.order.entity.Coupon;
import com.agency.crm.order.repository.CouponRepository;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CouponService {
    private final CouponRepository coupons;
    private final MedicineRepository medicines;
    private final MedicineCategoryRepository categories;
    private final AuditService audit;

    public Page<Coupon> list(Pageable page) {
        return coupons.findByDeletedAtIsNull(page);
    }

    public Coupon get(Long id) {
        return coupons.findByIdAndDeletedAtIsNull(id).orElseThrow(() -> new NotFoundException("Coupon", id));
    }

    @Transactional
    public Coupon save(Long id, CouponRequest request) {
        Coupon coupon = id == null ? new Coupon() : get(id);
        String code = request.code().strip().toUpperCase(Locale.ROOT);
        coupons.findByCodeIgnoreCaseAndDeletedAtIsNull(code)
                .filter(other -> !other.getId().equals(id))
                .ifPresent(other -> { throw new DuplicateException("Coupon code already exists"); });
        if (request.validTill().isBefore(request.validFrom())) {
            throw new BusinessRuleException("INVALID_COUPON_DATES", "Expiry must be on or after the start date");
        }
        if (request.discountType() == Coupon.DiscountType.PERCENT
                && request.discountValue().compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new BusinessRuleException("INVALID_COUPON_PERCENT", "Percentage discount cannot exceed 100");
        }
        if (request.usageLimit() != null && request.usageLimit() < coupon.getUsedCount()) {
            throw new BusinessRuleException("INVALID_COUPON_LIMIT", "Usage limit is lower than existing redemptions");
        }

        Coupon.AppliesTo target = request.appliesTo() == null ? Coupon.AppliesTo.ALL : request.appliesTo();
        Long referenceId = request.appliesRefId();
        switch (target) {
            case MEDICINE -> {
                if (referenceId == null || medicines.findByIdAndDeletedAtIsNull(referenceId).isEmpty()) {
                    throw new BusinessRuleException("COUPON_MEDICINE_REQUIRED", "Select a valid medicine");
                }
            }
            case CATEGORY -> {
                if (referenceId == null || categories.findByIdAndDeletedAtIsNull(referenceId).isEmpty()) {
                    throw new BusinessRuleException("COUPON_CATEGORY_REQUIRED", "Select a valid medicine category");
                }
            }
            default -> {
                if (referenceId != null) {
                    throw new BusinessRuleException("COUPON_REFERENCE_UNEXPECTED", "Only medicine and category coupons take a reference");
                }
            }
        }

        coupon.setCode(code);
        coupon.setDescription(request.description());
        coupon.setDiscountType(request.discountType());
        coupon.setDiscountValue(request.discountValue());
        coupon.setMaxDiscount(request.maxDiscount());
        coupon.setMinOrderValue(request.minOrderValue() == null ? BigDecimal.ZERO : request.minOrderValue());
        coupon.setValidFrom(request.validFrom());
        coupon.setValidTill(request.validTill());
        coupon.setUsageLimit(request.usageLimit());
        if (request.usageLimitPerPatient() != null) {
            coupon.setUsageLimitPerPatient(request.usageLimitPerPatient());
        }
        coupon.setAppliesTo(target);
        coupon.setAppliesRefId(referenceId);
        if (request.active() != null) {
            coupon.setActive(request.active());
        }
        coupons.save(coupon);
        audit.record("Coupon", coupon.getId(), id == null ? AuditLog.Action.CREATE : AuditLog.Action.UPDATE,
                "Saved coupon " + code);
        return coupon;
    }
}
