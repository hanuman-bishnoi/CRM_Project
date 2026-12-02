package com.agency.crm.workplace.web;

import com.agency.crm.workplace.service.AssetService;
import com.agency.crm.workplace.service.AssetService.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/assets")
@RequiredArgsConstructor
public class AssetController {
    private final AssetService assets;

    @GetMapping
    @PreAuthorize("hasAuthority('ASSET_VIEW')")
    public List<Asset> list(@RequestParam(defaultValue = "0") @Min(0) int page,
                            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return assets.list(page, size);
    }

    @GetMapping("/categories")
    @PreAuthorize("hasAuthority('ASSET_VIEW')")
    public List<Category> categories() {
        return assets.categories();
    }

    @PostMapping("/categories")
    @PreAuthorize("hasAuthority('ASSET_CREATE')")
    @ResponseStatus(HttpStatus.CREATED)
    public Category createCategory(@Valid @RequestBody CategoryRequest request) {
        return assets.saveCategory(null, request);
    }

    @PutMapping("/categories/{id}")
    @PreAuthorize("hasAuthority('ASSET_EDIT')")
    public Category updateCategory(@PathVariable Long id, @Valid @RequestBody CategoryRequest request) {
        return assets.saveCategory(id, request);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('ASSET_VIEW')")
    public Asset get(@PathVariable Long id) {
        return assets.get(id);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('ASSET_CREATE')")
    @ResponseStatus(HttpStatus.CREATED)
    public Asset create(@Valid @RequestBody AssetRequest request) {
        return assets.save(null, request);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('ASSET_EDIT')")
    public Asset update(@PathVariable Long id, @Valid @RequestBody AssetRequest request) {
        return assets.save(id, request);
    }

    @GetMapping("/{id}/assignments")
    @PreAuthorize("hasAuthority('ASSET_VIEW')")
    public List<Assignment> history(@PathVariable Long id) {
        return assets.history(id);
    }

    @PostMapping("/{id}/assignments")
    @PreAuthorize("hasAuthority('ASSET_ASSIGN')")
    @ResponseStatus(HttpStatus.CREATED)
    public Assignment assign(@PathVariable Long id, @Valid @RequestBody AssignRequest request) {
        return assets.assign(id, request);
    }

    @PostMapping("/{id}/return")
    @PreAuthorize("hasAuthority('ASSET_ASSIGN')")
    public Assignment giveBack(@PathVariable Long id, @Valid @RequestBody ReturnRequest request) {
        return assets.giveBack(id, request);
    }

    @PatchMapping("/assignments/{id}/acknowledge")
    @PreAuthorize("hasAuthority('ASSET_VIEW')")
    public Assignment acknowledge(@PathVariable Long id, @Valid @RequestBody AcknowledgeRequest request) {
        return assets.acknowledge(id, request);
    }
}
