package com.agency.crm.system.web;

import com.agency.crm.common.tenant.TenantService;
import com.agency.crm.common.tenant.TenantService.ProfileUpdate;
import com.agency.crm.common.tenant.TenantService.TenantProfile;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/system/tenant")
@RequiredArgsConstructor
public class TenantProfileController {
    private final TenantService tenants;

    @GetMapping
    @PreAuthorize("hasAuthority('SETTING_VIEW') and principal.admin")
    public TenantProfile get() {
        return tenants.currentProfile();
    }

    @PutMapping
    @PreAuthorize("hasAuthority('SETTING_EDIT') and principal.admin")
    public TenantProfile update(@Valid @RequestBody ProfileUpdate request) {
        return tenants.updateProfile(request);
    }
}
