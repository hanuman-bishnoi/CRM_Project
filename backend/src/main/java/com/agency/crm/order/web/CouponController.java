package com.agency.crm.order.web;

import com.agency.crm.common.web.PageResponse;
import com.agency.crm.order.dto.CouponRequest;
import com.agency.crm.order.entity.Coupon;
import com.agency.crm.order.service.CouponService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/coupons")
@RequiredArgsConstructor
public class CouponController {
    private final CouponService coupons;

    @GetMapping
    @PreAuthorize("hasAuthority('COUPON_VIEW')")
    public PageResponse<Coupon> list(@PageableDefault(sort = "validTill", direction = Sort.Direction.DESC) Pageable page) {
        return PageResponse.of(coupons.list(page));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('COUPON_VIEW')")
    public Coupon get(@PathVariable Long id) {
        return coupons.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('COUPON_CREATE')")
    public Coupon create(@Valid @RequestBody CouponRequest request) {
        return coupons.save(null, request);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('COUPON_EDIT')")
    public Coupon update(@PathVariable Long id, @Valid @RequestBody CouponRequest request) {
        return coupons.save(id, request);
    }
}
