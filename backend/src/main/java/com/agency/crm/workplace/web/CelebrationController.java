package com.agency.crm.workplace.web;

import com.agency.crm.workplace.service.CelebrationService;
import com.agency.crm.workplace.service.CelebrationService.Celebration;
import com.agency.crm.workplace.service.CelebrationService.MonthlyCelebration;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/celebrations")
@RequiredArgsConstructor
public class CelebrationController {
    private final CelebrationService celebrations;

    @GetMapping("/today")
    @PreAuthorize("hasAuthority('CELEBRATION_VIEW')")
    public List<Celebration> today() {
        return celebrations.today();
    }

    @GetMapping
    @PreAuthorize("hasAuthority('CELEBRATION_VIEW')")
    public List<MonthlyCelebration> month(@RequestParam(required = false) @Min(1) @Max(12) Integer month) {
        return celebrations.monthly(month);
    }

    @GetMapping("/settings/auto-announcement")
    @PreAuthorize("hasAuthority('CELEBRATION_EDIT')")
    public AutoAnnouncement autoAnnouncement() {
        return new AutoAnnouncement(celebrations.autoAnnouncement());
    }

    @PutMapping("/settings/auto-announcement")
    @PreAuthorize("hasAuthority('CELEBRATION_EDIT')")
    public AutoAnnouncement updateAutoAnnouncement(@Valid @RequestBody AutoAnnouncement request) {
        return new AutoAnnouncement(celebrations.setAutoAnnouncement(request.enabled()));
    }

    public record AutoAnnouncement(@NotNull Boolean enabled) {}
}
