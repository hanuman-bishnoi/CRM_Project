package com.agency.crm.lead.web;

import com.agency.crm.common.web.ActionResponse;
import com.agency.crm.lead.service.LeadDuplicateService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/leads/duplicates")
@PreAuthorize("hasAuthority('LEAD_MERGE')")
@RequiredArgsConstructor
public class LeadDuplicateController {
    private final LeadDuplicateService duplicates;

    @GetMapping
    public List<LeadDuplicateService.Pair> list(@RequestParam(defaultValue = "0") @Min(0) long afterLeft,
            @RequestParam(defaultValue = "0") @Min(0) long afterRight,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int limit) {
        return duplicates.list(afterLeft, afterRight, limit);
    }

    @PostMapping("/keep-both")
    public ActionResponse keepBoth(@Valid @RequestBody Decision request) {
        duplicates.keepBoth(request.keepId(), request.otherId());
        return ActionResponse.ok("Kept both leads");
    }

    @PostMapping("/merge")
    public ActionResponse merge(@Valid @RequestBody Decision request) {
        duplicates.merge(request.keepId(), request.otherId());
        return ActionResponse.ok("Merged duplicate lead");
    }

    public record Decision(@NotNull @Positive Long keepId, @NotNull @Positive Long otherId) {}
}
