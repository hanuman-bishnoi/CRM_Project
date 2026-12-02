package com.agency.crm.workplace.web;

import com.agency.crm.workplace.service.AnnouncementService;
import com.agency.crm.workplace.service.AnnouncementService.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/announcements")
@RequiredArgsConstructor
public class AnnouncementController {
    private final AnnouncementService announcements;

    @GetMapping
    @PreAuthorize("hasAuthority('ANNOUNCEMENT_VIEW')")
    public List<Announcement> feed(@RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return announcements.feed(page, size);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ANNOUNCEMENT_CREATE')")
    public Announcement create(@Valid @RequestBody AnnouncementRequest request) {
        return announcements.create(request);
    }

    @PostMapping("/{id}/publish")
    @PreAuthorize("hasAnyAuthority('ANNOUNCEMENT_CREATE', 'ANNOUNCEMENT_EDIT')")
    public Announcement publish(@PathVariable Long id) {
        return announcements.publish(id);
    }

    @PatchMapping("/{id}/archive")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('ANNOUNCEMENT_EDIT')")
    public void archive(@PathVariable Long id) {
        announcements.archive(id);
    }

    @PostMapping("/{id}/read")
    @PreAuthorize("hasAuthority('ANNOUNCEMENT_VIEW')")
    public ReadReceipt read(@PathVariable Long id) {
        return announcements.read(id, false);
    }

    @PostMapping("/{id}/acknowledge")
    @PreAuthorize("hasAuthority('ANNOUNCEMENT_VIEW')")
    public ReadReceipt acknowledge(@PathVariable Long id) {
        return announcements.read(id, true);
    }

    @GetMapping("/{id}/reads")
    @PreAuthorize("hasAnyAuthority('ANNOUNCEMENT_CREATE', 'ANNOUNCEMENT_EDIT')")
    public List<Reader> readers(@PathVariable Long id,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return announcements.readers(id, page, size);
    }
}
