package com.agency.crm.lead.web;

import com.agency.crm.common.web.ActionResponse;
import com.agency.crm.lead.dto.LeadDtos.CustomFieldRequest;
import com.agency.crm.lead.dto.LeadDtos.CustomFieldResponse;
import com.agency.crm.lead.dto.LeadDtos.LeadSourceRequest;
import com.agency.crm.lead.dto.LeadDtos.LeadSourceResponse;
import com.agency.crm.lead.dto.LeadDtos.LeadStatusRequest;
import com.agency.crm.lead.dto.LeadDtos.LeadStatusResponse;
import com.agency.crm.lead.dto.LeadDtos.SaveTagRequest;
import com.agency.crm.lead.dto.LeadDtos.TagResponse;
import com.agency.crm.lead.service.CustomFieldService;
import com.agency.crm.lead.service.LeadSettingsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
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
@RequestMapping("/api/v1/lead-settings")
@RequiredArgsConstructor
@Tag(name = "Lead settings", description = "Statuses, sources, tags and custom fields")
public class LeadSettingsController {

    private final LeadSettingsService settingsService;
    private final CustomFieldService customFieldService;

    // ------------------------------------------------------------- sources

    @GetMapping("/sources")
    @PreAuthorize("hasAuthority('LEAD_VIEW')")
    public List<LeadSourceResponse> listSources(@RequestParam(defaultValue = "false") boolean activeOnly) {
        return settingsService.listSources(activeOnly);
    }

    @PostMapping("/sources")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('LEAD_SETTING_CREATE')")
    public LeadSourceResponse createSource(@Valid @RequestBody LeadSourceRequest request) {
        return settingsService.createSource(request);
    }

    @PutMapping("/sources/{id}")
    @PreAuthorize("hasAuthority('LEAD_SETTING_EDIT')")
    public LeadSourceResponse updateSource(@PathVariable Long id,
                                           @Valid @RequestBody LeadSourceRequest request) {
        return settingsService.updateSource(id, request);
    }

    @DeleteMapping("/sources/{id}")
    @PreAuthorize("hasAuthority('LEAD_SETTING_DELETE')")
    public ActionResponse deleteSource(@PathVariable Long id) {
        settingsService.deleteSource(id);
        return ActionResponse.ok("Source deleted");
    }

    // ------------------------------------------------------------ statuses

    @GetMapping("/statuses")
    @PreAuthorize("hasAuthority('LEAD_VIEW')")
    public List<LeadStatusResponse> listStatuses(@RequestParam(defaultValue = "false") boolean activeOnly) {
        return settingsService.listStatuses(activeOnly);
    }

    @PostMapping("/statuses")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('LEAD_SETTING_CREATE')")
    public LeadStatusResponse createStatus(@Valid @RequestBody LeadStatusRequest request) {
        return settingsService.createStatus(request);
    }

    @PutMapping("/statuses/{id}")
    @PreAuthorize("hasAuthority('LEAD_SETTING_EDIT')")
    public LeadStatusResponse updateStatus(@PathVariable Long id,
                                           @Valid @RequestBody LeadStatusRequest request) {
        return settingsService.updateStatus(id, request);
    }

    @PostMapping("/statuses/reorder")
    @PreAuthorize("hasAuthority('LEAD_SETTING_EDIT')")
    @Operation(summary = "Save the drag-and-drop order of statuses")
    public ActionResponse reorderStatuses(@RequestBody List<Long> orderedIds) {
        settingsService.reorderStatuses(orderedIds);
        return ActionResponse.ok("Order saved");
    }

    @DeleteMapping("/statuses/{id}")
    @PreAuthorize("hasAuthority('LEAD_SETTING_DELETE')")
    public ActionResponse deleteStatus(@PathVariable Long id) {
        settingsService.deleteStatus(id);
        return ActionResponse.ok("Status deleted");
    }

    // ---------------------------------------------------------------- tags

    @GetMapping("/tags")
    @PreAuthorize("hasAuthority('LEAD_VIEW')")
    public List<TagResponse> listTags() {
        return settingsService.listTags();
    }

    @PostMapping("/tags")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('LEAD_SETTING_CREATE')")
    public TagResponse createTag(@Valid @RequestBody SaveTagRequest request) {
        return settingsService.createTag(request);
    }

    @PutMapping("/tags/{id}")
    @PreAuthorize("hasAuthority('LEAD_SETTING_EDIT')")
    public TagResponse updateTag(@PathVariable Long id, @Valid @RequestBody SaveTagRequest request) {
        return settingsService.updateTag(id, request);
    }

    @DeleteMapping("/tags/{id}")
    @PreAuthorize("hasAuthority('LEAD_SETTING_DELETE')")
    public ActionResponse deleteTag(@PathVariable Long id) {
        settingsService.deleteTag(id);
        return ActionResponse.ok("Tag deleted");
    }

    // ------------------------------------------------------- custom fields

    @GetMapping("/custom-fields")
    @PreAuthorize("hasAuthority('LEAD_VIEW')")
    @Operation(summary = "Custom field definitions for an entity type")
    public List<CustomFieldResponse> listCustomFields(
            @RequestParam(defaultValue = "LEAD") String entityType) {
        return customFieldService.list(entityType);
    }

    @PostMapping("/custom-fields")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('LEAD_SETTING_CREATE')")
    public CustomFieldResponse createCustomField(@Valid @RequestBody CustomFieldRequest request) {
        return customFieldService.create(request);
    }

    @PutMapping("/custom-fields/{id}")
    @PreAuthorize("hasAuthority('LEAD_SETTING_EDIT')")
    public CustomFieldResponse updateCustomField(@PathVariable Long id,
                                                 @Valid @RequestBody CustomFieldRequest request) {
        return customFieldService.update(id, request);
    }

    @DeleteMapping("/custom-fields/{id}")
    @PreAuthorize("hasAuthority('LEAD_SETTING_DELETE')")
    public ActionResponse deleteCustomField(@PathVariable Long id) {
        customFieldService.delete(id);
        return ActionResponse.ok("Custom field deleted");
    }
}
