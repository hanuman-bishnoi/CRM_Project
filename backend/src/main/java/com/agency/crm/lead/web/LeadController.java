package com.agency.crm.lead.web;

import com.agency.crm.common.excel.ExcelService;
import com.agency.crm.common.web.ActionResponse;
import com.agency.crm.common.web.PageResponse;
import com.agency.crm.lead.dto.LeadDtos.ActivityResponse;
import com.agency.crm.lead.dto.LeadDtos.AddNoteRequest;
import com.agency.crm.lead.dto.LeadDtos.AssignRequest;
import com.agency.crm.lead.dto.LeadDtos.BulkAssignRequest;
import com.agency.crm.lead.dto.LeadDtos.BulkStatusRequest;
import com.agency.crm.lead.dto.LeadDtos.ChangeStatusRequest;
import com.agency.crm.lead.dto.LeadDtos.CreateLeadRequest;
import com.agency.crm.lead.dto.LeadDtos.DuplicateCheckResponse;
import com.agency.crm.lead.dto.LeadDtos.LeadListItem;
import com.agency.crm.lead.dto.LeadDtos.LeadResponse;
import com.agency.crm.lead.dto.LeadDtos.NoteResponse;
import com.agency.crm.lead.dto.LeadDtos.UpdateLeadRequest;
import com.agency.crm.lead.service.LeadService;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/leads")
@RequiredArgsConstructor
@Tag(name = "Leads", description = "Lead management, assignment and timeline")
public class LeadController {

    private final LeadService leadService;
    private final ExcelService excelService;
    private final AuditService auditService;

    @GetMapping
    @PreAuthorize("hasAuthority('LEAD_VIEW')")
    @Operation(summary = "List leads",
            description = "Results are limited to the caller's data scope: own, team, branch or all.")
    public PageResponse<LeadListItem> list(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) List<Long> statusIds,
            @RequestParam(required = false) List<Long> sourceIds,
            @RequestParam(required = false) Long assignedTo,
            @RequestParam(required = false) Long teamId,
            @RequestParam(required = false) Long branchId,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) List<Long> tagIds,
            @RequestParam(required = false) Instant createdFrom,
            @RequestParam(required = false) Instant createdTo,
            @RequestParam(required = false) Boolean followUpOverdue,
            @PageableDefault(size = 25, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        Page<LeadListItem> page = leadService.search(query, statusIds, sourceIds, assignedTo, teamId,
                branchId, city, tagIds, createdFrom, createdTo, followUpOverdue, pageable);
        return PageResponse.of(page);
    }

    @GetMapping("/kanban-counts")
    @PreAuthorize("hasAuthority('LEAD_VIEW')")
    @Operation(summary = "Lead counts per status for the Kanban board")
    public Map<Long, Long> kanbanCounts() {
        return leadService.countsByStatus();
    }

    @GetMapping("/call-queue")
    @PreAuthorize("hasAuthority('LEAD_VIEW')")
    @Operation(summary = "Today's call list in priority order (telecaller My Day)")
    public List<LeadListItem> callQueue(@RequestParam(required = false) Long userId,
                                        @RequestParam(defaultValue = "50") int limit) {
        return leadService.callQueue(userId, limit);
    }

    @GetMapping("/stale")
    @PreAuthorize("hasAuthority('LEAD_VIEW')")
    @Operation(summary = "Leads with no activity for N hours")
    public PageResponse<LeadListItem> stale(@RequestParam(required = false) Integer hours,
                                            @RequestParam(required = false) Long assignedTo,
                                            @PageableDefault(size = 25) Pageable pageable) {
        return PageResponse.of(leadService.stale(hours, assignedTo, pageable));
    }

    @GetMapping("/check-duplicate")
    @PreAuthorize("hasAuthority('LEAD_VIEW')")
    @Operation(summary = "Check a phone or email before saving the form")
    public DuplicateCheckResponse checkDuplicate(@RequestParam String phone,
                                                 @RequestParam(required = false) String email) {
        return leadService.checkDuplicate(phone, email);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('LEAD_VIEW')")
    public LeadResponse get(@PathVariable Long id) {
        return leadService.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('LEAD_CREATE')")
    @Operation(summary = "Create a lead",
            description = "Returns 409 DUPLICATE with the existing lead id when the phone or email is "
                    + "already present. Send forceCreate=true to override.")
    public LeadResponse create(@Valid @RequestBody CreateLeadRequest request) {
        return leadService.create(request);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('LEAD_EDIT')")
    public LeadResponse update(@PathVariable Long id, @Valid @RequestBody UpdateLeadRequest request) {
        return leadService.update(id, request);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAuthority('LEAD_EDIT')")
    @Operation(summary = "Change status, with a reason where the status requires one")
    public LeadResponse changeStatus(@PathVariable Long id,
                                     @Valid @RequestBody ChangeStatusRequest request) {
        return leadService.changeStatus(id, request);
    }

    @PostMapping("/{id}/assign")
    @PreAuthorize("hasAuthority('LEAD_ASSIGN')")
    public LeadResponse assign(@PathVariable Long id, @Valid @RequestBody AssignRequest request) {
        return leadService.assign(id, request);
    }

    @PostMapping("/bulk-assign")
    @PreAuthorize("hasAuthority('LEAD_ASSIGN')")
    @Operation(summary = "Assign many leads at once, optionally round-robin across a team")
    public Map<String, Object> bulkAssign(@Valid @RequestBody BulkAssignRequest request) {
        return leadService.bulkAssign(request);
    }

    @PostMapping("/bulk-status")
    @PreAuthorize("hasAuthority('LEAD_EDIT')")
    public Map<String, Object> bulkStatus(@Valid @RequestBody BulkStatusRequest request) {
        return leadService.bulkChangeStatus(request);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('LEAD_DELETE')")
    @Operation(summary = "Soft delete a lead")
    public ActionResponse delete(@PathVariable Long id) {
        leadService.softDelete(id);
        return ActionResponse.ok("Lead deleted");
    }

    @PostMapping("/{id}/restore")
    @PreAuthorize("hasAuthority('LEAD_DELETE')")
    public ActionResponse restore(@PathVariable Long id) {
        leadService.restore(id);
        return ActionResponse.ok("Lead restored");
    }

    // --------------------------------------------------------------- notes

    @GetMapping("/{id}/notes")
    @PreAuthorize("hasAuthority('LEAD_VIEW')")
    public List<NoteResponse> notes(@PathVariable Long id) {
        return leadService.listNotes(id);
    }

    @PostMapping("/{id}/notes")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('LEAD_EDIT')")
    public NoteResponse addNote(@PathVariable Long id, @Valid @RequestBody AddNoteRequest request) {
        return leadService.addNote(id, request);
    }

    @DeleteMapping("/{id}/notes/{noteId}")
    @PreAuthorize("hasAuthority('LEAD_EDIT')")
    public ActionResponse deleteNote(@PathVariable Long id, @PathVariable Long noteId) {
        leadService.deleteNote(id, noteId);
        return ActionResponse.ok("Note deleted");
    }

    // ------------------------------------------------------------ timeline

    @GetMapping("/{id}/timeline")
    @PreAuthorize("hasAuthority('LEAD_VIEW')")
    @Operation(summary = "Complete activity timeline for a lead")
    public PageResponse<ActivityResponse> timeline(@PathVariable Long id,
                                                   @PageableDefault(size = 30) Pageable pageable) {
        return PageResponse.of(leadService.timeline(id, pageable));
    }

    // -------------------------------------------------------------- export

    @GetMapping("/export")
    @PreAuthorize("hasAuthority('LEAD_EXPORT')")
    @Operation(summary = "Export selected columns from the filtered leads to Excel or CSV")
    public ResponseEntity<byte[]> export(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) List<Long> statusIds,
            @RequestParam(required = false) List<Long> sourceIds,
            @RequestParam(required = false) Long assignedTo,
            @RequestParam(required = false) Long teamId,
            @RequestParam(required = false) Long branchId,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) List<Long> tagIds,
            @RequestParam(required = false) Instant createdFrom,
            @RequestParam(required = false) Instant createdTo,
            @RequestParam(required = false) Boolean followUpOverdue,
            @RequestParam(required = false) List<String> fields,
            @RequestParam(defaultValue = "xlsx") String format) {

        String extension = format.toLowerCase(java.util.Locale.ROOT);
        if (!extension.equals("csv") && !extension.equals("xlsx")) {
            throw new com.agency.crm.common.exception.BusinessRuleException("EXPORT_FORMAT", "Select CSV or Excel");
        }

        Page<LeadListItem> page = leadService.search(query, statusIds, sourceIds, assignedTo, teamId,
                branchId, city, tagIds, createdFrom, createdTo, followUpOverdue,
                PageRequest.of(0, 10_000, Sort.by(Sort.Direction.DESC, "createdAt")));

        List<ExcelService.Column<LeadListItem>> columns = List.of(
                new ExcelService.Column<>("Lead ID", LeadListItem::id),
                new ExcelService.Column<>("Name", LeadListItem::name),
                new ExcelService.Column<>("Phone", LeadListItem::phone),
                new ExcelService.Column<>("Source", LeadListItem::sourceName),
                new ExcelService.Column<>("Status", LeadListItem::statusName),
                new ExcelService.Column<>("Assigned to", LeadListItem::assignedToName),
                new ExcelService.Column<>("City", LeadListItem::city),
                new ExcelService.Column<>("Last contacted", LeadListItem::lastContactedAt),
                new ExcelService.Column<>("Next follow-up", LeadListItem::nextFollowUpAt),
                new ExcelService.Column<>("Created", LeadListItem::createdAt));

        if (fields != null) {
            var keys = List.of("id", "name", "phone", "source", "status", "assignee", "city",
                    "lastContacted", "nextFollowUp", "created");
            var available = new java.util.LinkedHashMap<String, ExcelService.Column<LeadListItem>>();
            for (int index = 0; index < keys.size(); index++) available.put(keys.get(index), columns.get(index));
            if (fields.isEmpty() || !available.keySet().containsAll(fields)) {
                throw new com.agency.crm.common.exception.BusinessRuleException("EXPORT_FIELDS", "Select valid lead columns");
            }
            columns = fields.stream().distinct().map(available::get).toList();
        }
        byte[] content = extension.equals("csv") ? excelService.writeCsv(columns, page.getContent())
                : excelService.write("Leads", columns, page.getContent());
        auditService.record("Lead", null, AuditLog.Action.EXPORT,
                "Exported " + page.getNumberOfElements() + " lead(s) as " + extension);

        return ResponseEntity.ok()
                .cacheControl(org.springframework.http.CacheControl.noStore())
                .contentType(MediaType.parseMediaType(extension.equals("csv") ? "text/csv;charset=UTF-8"
                        : "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("leads-" + java.time.LocalDate.now() + "." + extension).build().toString())
                .body(content);
    }
}
