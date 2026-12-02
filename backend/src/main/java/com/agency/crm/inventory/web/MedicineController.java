package com.agency.crm.inventory.web;

import com.agency.crm.common.web.ActionResponse;
import com.agency.crm.common.web.PageResponse;
import com.agency.crm.inventory.dto.InventoryDtos.CategoryRequest;
import com.agency.crm.inventory.dto.InventoryDtos.ManufacturerRequest;
import com.agency.crm.inventory.dto.InventoryDtos.MedicineListItem;
import com.agency.crm.inventory.dto.InventoryDtos.MedicineRequest;
import com.agency.crm.inventory.dto.InventoryDtos.MedicineResponse;
import com.agency.crm.inventory.dto.InventoryDtos.SaltRequest;
import com.agency.crm.inventory.dto.InventoryDtos.SaltResponse;
import com.agency.crm.inventory.entity.Manufacturer;
import com.agency.crm.inventory.entity.Medicine;
import com.agency.crm.inventory.entity.MedicineCategory;
import com.agency.crm.inventory.service.MedicineService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/medicines")
@RequiredArgsConstructor
@Tag(name = "Medicines", description = "Medicine master, salts, categories and alternatives")
public class MedicineController {

    private final MedicineService medicineService;

    @GetMapping
    @PreAuthorize("hasAuthority('MEDICINE_VIEW')")
    public PageResponse<MedicineListItem> list(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) Long manufacturerId,
            @RequestParam(required = false) Medicine.ScheduleType scheduleType,
            @RequestParam(required = false) Boolean active,
            @PageableDefault(size = 25, sort = "brandName", direction = Sort.Direction.ASC)
            Pageable pageable) {
        return PageResponse.of(medicineService.search(query, categoryId, manufacturerId,
                scheduleType, active, pageable));
    }

    @GetMapping("/search")
    @PreAuthorize("hasAuthority('MEDICINE_VIEW')")
    @Operation(summary = "Type-ahead search for the order and prescription screens")
    public List<MedicineListItem> quickSearch(@RequestParam String term,
                                              @RequestParam(defaultValue = "15") int limit) {
        return medicineService.quickSearch(term, limit);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('MEDICINE_VIEW')")
    public MedicineResponse get(@PathVariable Long id) {
        return medicineService.get(id);
    }

    @GetMapping("/{id}/alternatives")
    @PreAuthorize("hasAuthority('MEDICINE_VIEW')")
    @Operation(summary = "Generic alternatives with the same salt")
    public List<MedicineListItem> alternatives(@PathVariable Long id) {
        return medicineService.alternatives(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('MEDICINE_CREATE')")
    @Operation(summary = "Create a medicine",
            description = "A Schedule H, H1, X or narcotic medicine is always marked as "
                    + "prescription-required, whatever the request says.")
    public MedicineResponse create(@Valid @RequestBody MedicineRequest request) {
        return medicineService.create(request);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('MEDICINE_EDIT')")
    public MedicineResponse update(@PathVariable Long id, @Valid @RequestBody MedicineRequest request) {
        return medicineService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('MEDICINE_DELETE')")
    @Operation(summary = "Deactivate a medicine (refused while stock remains)")
    public ActionResponse deactivate(@PathVariable Long id) {
        medicineService.deactivate(id);
        return ActionResponse.ok("Medicine deactivated");
    }

    // ---------------------------------------------------------- reference

    @GetMapping("/categories")
    @PreAuthorize("hasAuthority('MEDICINE_VIEW')")
    public List<CategoryItem> categories() {
        return medicineService.categories().stream()
                .map(category -> new CategoryItem(category.getId(), category.getName(),
                        category.getParentId(), category.isActive()))
                .toList();
    }

    @PostMapping("/categories")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('MEDICINE_CREATE')")
    public CategoryItem createCategory(@Valid @RequestBody CategoryRequest request) {
        MedicineCategory category = medicineService.createCategory(request);
        return new CategoryItem(category.getId(), category.getName(), category.getParentId(),
                category.isActive());
    }

    @GetMapping("/manufacturers")
    @PreAuthorize("hasAuthority('MEDICINE_VIEW')")
    public List<ManufacturerItem> manufacturers() {
        return medicineService.manufacturers().stream()
                .map(manufacturer -> new ManufacturerItem(manufacturer.getId(),
                        manufacturer.getName(), manufacturer.getCity(), manufacturer.isActive()))
                .toList();
    }

    @PostMapping("/manufacturers")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('MEDICINE_CREATE')")
    public ManufacturerItem createManufacturer(@Valid @RequestBody ManufacturerRequest request) {
        Manufacturer manufacturer = medicineService.createManufacturer(request);
        return new ManufacturerItem(manufacturer.getId(), manufacturer.getName(),
                manufacturer.getCity(), manufacturer.isActive());
    }

    @GetMapping("/salts")
    @PreAuthorize("hasAuthority('MEDICINE_VIEW')")
    public List<SaltResponse> salts() {
        return medicineService.salts();
    }

    @PostMapping("/salts")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('MEDICINE_CREATE')")
    public SaltResponse createSalt(@Valid @RequestBody SaltRequest request) {
        return medicineService.createSalt(request);
    }

    public record CategoryItem(Long id, String name, Long parentId, boolean active) {
    }

    public record ManufacturerItem(Long id, String name, String city, boolean active) {
    }
}
