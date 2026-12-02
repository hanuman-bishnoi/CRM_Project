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
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class AssetController {
    private final AssetService assets;

    @GetMapping("/assets")
    @PreAuthorize("hasAuthority('ASSET_VIEW')")
    public List<Asset> list(@RequestParam(defaultValue = "0") @Min(0) int page,
                            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return assets.list(page, size);
    }

    @GetMapping("/assets/categories")
    @PreAuthorize("hasAuthority('ASSET_VIEW')")
    public List<Category> categories() {
        return assets.categories();
    }

    @PostMapping("/assets/categories")
    @PreAuthorize("hasAuthority('ASSET_CREATE')")
    @ResponseStatus(HttpStatus.CREATED)
    public Category createCategory(@Valid @RequestBody CategoryRequest request) {
        return assets.saveCategory(null, request);
    }

    @PutMapping("/assets/categories/{id}")
    @PreAuthorize("hasAuthority('ASSET_EDIT')")
    public Category updateCategory(@PathVariable Long id, @Valid @RequestBody CategoryRequest request) {
        return assets.saveCategory(id, request);
    }

    @GetMapping("/assets/{id}")
    @PreAuthorize("hasAuthority('ASSET_VIEW')")
    public Asset get(@PathVariable Long id) {
        return assets.get(id);
    }

    @GetMapping("/assets/mine")
    @PreAuthorize("hasAuthority('ASSET_VIEW')")
    public List<Asset> mine() {
        return assets.mine();
    }

    @GetMapping("/employees/{employeeId}/assets")
    @PreAuthorize("hasAuthority('ASSET_VIEW')")
    public List<Asset> employeeAssets(@PathVariable Long employeeId) {
        return assets.forEmployee(employeeId);
    }

    @PostMapping("/assets")
    @PreAuthorize("hasAuthority('ASSET_CREATE')")
    @ResponseStatus(HttpStatus.CREATED)
    public Asset create(@Valid @RequestBody AssetRequest request) {
        return assets.save(null, request);
    }

    @PutMapping("/assets/{id}")
    @PreAuthorize("hasAuthority('ASSET_EDIT')")
    public Asset update(@PathVariable Long id, @Valid @RequestBody AssetRequest request) {
        return assets.save(id, request);
    }

    @GetMapping("/assets/{id}/assignments")
    @PreAuthorize("hasAuthority('ASSET_VIEW')")
    public List<Assignment> history(@PathVariable Long id) {
        return assets.history(id);
    }

    @PostMapping("/assets/{id}/assignments")
    @PreAuthorize("hasAuthority('ASSET_ASSIGN')")
    @ResponseStatus(HttpStatus.CREATED)
    public Assignment assign(@PathVariable Long id, @Valid @RequestBody AssignRequest request) {
        return assets.assign(id, request);
    }

    @PostMapping("/assets/{id}/return")
    @PreAuthorize("hasAuthority('ASSET_ASSIGN')")
    public Assignment giveBack(@PathVariable Long id, @Valid @RequestBody ReturnRequest request) {
        return assets.giveBack(id, request);
    }

    @PatchMapping("/assets/assignments/{id}/acknowledge")
    @PreAuthorize("hasAuthority('ASSET_VIEW')")
    public Assignment acknowledge(@PathVariable Long id, @Valid @RequestBody AcknowledgeRequest request) {
        return assets.acknowledge(id, request);
    }
}
