package com.agency.crm.workplace.web;

import com.agency.crm.workplace.service.CelebrationService;
import com.agency.crm.workplace.service.CelebrationService.Celebration;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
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
}
