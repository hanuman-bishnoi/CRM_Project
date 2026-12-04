package com.agency.crm.telecaller.web;

import com.agency.crm.common.web.ActionResponse;
import com.agency.crm.telecaller.dto.TelecallerDtos.DispositionRequest;
import com.agency.crm.telecaller.dto.TelecallerDtos.DispositionResponse;
import com.agency.crm.telecaller.dto.TelecallerDtos.ScriptRequest;
import com.agency.crm.telecaller.dto.TelecallerDtos.ScriptResponse;
import com.agency.crm.telecaller.service.TelecallerSettingsService;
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
@RequestMapping("/api/v1/telecaller")
@RequiredArgsConstructor
@Tag(name = "Telecaller settings", description = "Dispositions and call scripts")
public class TelecallerSettingsController {

    private final TelecallerSettingsService settingsService;

    @GetMapping("/dispositions")
    @PreAuthorize("hasAuthority('CALL_VIEW')")
    public List<DispositionResponse> listDispositions(
            @RequestParam(defaultValue = "false") boolean activeOnly) {
        return settingsService.listDispositions(activeOnly);
    }

    @PostMapping("/dispositions")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('CALL_SCRIPT_CREATE')")
    public DispositionResponse createDisposition(@Valid @RequestBody DispositionRequest request) {
        return settingsService.createDisposition(request);
    }

    @PutMapping("/dispositions/{id}")
    @PreAuthorize("hasAuthority('CALL_SCRIPT_EDIT')")
    public DispositionResponse updateDisposition(@PathVariable Long id,
                                                 @Valid @RequestBody DispositionRequest request) {
        return settingsService.updateDisposition(id, request);
    }

    @DeleteMapping("/dispositions/{id}")
    @PreAuthorize("hasAuthority('CALL_SCRIPT_DELETE')")
    @Operation(summary = "Delete a disposition",
            description = "A disposition already used on calls is deactivated instead of deleted, "
                    + "so call history stays readable.")
    public ActionResponse deleteDisposition(@PathVariable Long id) {
        settingsService.deleteDisposition(id);
        return ActionResponse.ok("Disposition removed");
    }

    @GetMapping("/scripts")
    @PreAuthorize("hasAuthority('CALL_SCRIPT_VIEW')")
    public List<ScriptResponse> listScripts(@RequestParam(defaultValue = "false") boolean activeOnly) {
        return settingsService.listScripts(activeOnly);
    }

    @GetMapping("/scripts/{id}")
    @PreAuthorize("hasAuthority('CALL_SCRIPT_VIEW')")
    public ScriptResponse getScript(@PathVariable Long id) {
        return settingsService.getScript(id);
    }

    @GetMapping("/scripts/{id}/revisions")
    @PreAuthorize("hasAuthority('CALL_SCRIPT_VIEW')")
    public List<TelecallerSettingsService.RevisionSummary> revisions(@PathVariable Long id) {
        return settingsService.listRevisions(id);
    }

    @GetMapping("/scripts/{id}/revisions/{version}")
    @PreAuthorize("hasAuthority('CALL_SCRIPT_VIEW')")
    public TelecallerSettingsService.ScriptRevision revision(@PathVariable Long id, @PathVariable int version) {
        return settingsService.getRevision(id, version);
    }

    @PostMapping("/scripts")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('CALL_SCRIPT_CREATE')")
    @Operation(summary = "Create a call script",
            description = "A compliance note is always stored: a telecaller must not advise a dose "
                    + "or suggest medicine.")
    public ScriptResponse createScript(@Valid @RequestBody ScriptRequest request) {
        return settingsService.createScript(request);
    }

    @PutMapping("/scripts/{id}")
    @PreAuthorize("hasAuthority('CALL_SCRIPT_EDIT')")
    @Operation(summary = "Update a script; a body change bumps the version number")
    public ScriptResponse updateScript(@PathVariable Long id, @Valid @RequestBody ScriptRequest request) {
        return settingsService.updateScript(id, request);
    }

    @DeleteMapping("/scripts/{id}")
    @PreAuthorize("hasAuthority('CALL_SCRIPT_DELETE')")
    public ActionResponse deleteScript(@PathVariable Long id) {
        settingsService.deleteScript(id);
        return ActionResponse.ok("Script removed");
    }
}
