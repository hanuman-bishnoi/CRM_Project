package com.agency.crm.telecaller.web;

import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.web.ActionResponse;
import com.agency.crm.common.web.PageResponse;
import com.agency.crm.lead.service.LeadService;
import com.agency.crm.system.service.FileService;
import com.agency.crm.telecaller.dto.TelecallerDtos.AgentDaySummary;
import com.agency.crm.telecaller.dto.TelecallerDtos.CallLogResponse;
import com.agency.crm.telecaller.dto.TelecallerDtos.CallTotals;
import com.agency.crm.telecaller.dto.TelecallerDtos.LogCallRequest;
import com.agency.crm.telecaller.dto.TelecallerDtos.MyDayResponse;
import com.agency.crm.telecaller.dto.TelecallerDtos.RecordingResponse;
import com.agency.crm.telecaller.entity.CallLog;
import com.agency.crm.telecaller.service.CallService;
import com.agency.crm.telecaller.service.FollowUpService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

@RestController
@RequestMapping("/api/v1/calls")
@RequiredArgsConstructor
@Tag(name = "Calls", description = "Manual call logging and recording upload")
public class CallController {

    private final CallService callService;
    private final FollowUpService followUpService;
    private final LeadService leadService;
    private final UserRepository userRepository;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('CALL_CREATE')")
    @Operation(summary = "Log a call",
            description = "The call is dialled on the agent's phone; this records the outcome, "
                    + "updates the lead timeline and can schedule the next follow-up in one step.")
    public CallLogResponse logCall(@Valid @RequestBody LogCallRequest request) {
        return callService.logCall(request);
    }

    @GetMapping
    @PreAuthorize("hasAuthority('CALL_VIEW')")
    @Operation(summary = "Call log list with filters")
    public PageResponse<CallLogResponse> list(
            @RequestParam(required = false) Long leadId,
            @RequestParam(required = false) Long patientId,
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) Long dispositionId,
            @RequestParam(required = false) CallLog.Status status,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @PageableDefault(size = 25) Pageable pageable) {
        return PageResponse.of(callService.search(leadId, patientId, userId, dispositionId,
                status, from, to, pageable));
    }

    @GetMapping("/totals")
    @PreAuthorize("hasAuthority('CALL_VIEW')")
    @Operation(summary = "Calls, connected count and talk time for a period")
    public CallTotals totals(@RequestParam(required = false) Long userId,
                             @RequestParam(required = false) Instant from,
                             @RequestParam(required = false) Instant to) {
        Instant start = from != null ? from : startOfToday();
        Instant end = to != null ? to : Instant.now();
        return callService.totals(userId, start, end);
    }

    @GetMapping("/my-day")
    @PreAuthorize("hasAuthority('CALL_VIEW')")
    @Operation(summary = "Telecaller My Day: KPIs, overdue follow-ups and today's follow-ups")
    public MyDayResponse myDay() {
        Long userId = SecurityUtils.requireUserId();
        Instant dayStart = startOfToday();
        Instant now = Instant.now();

        CallTotals totals = callService.totals(userId, dayStart, now);
        long overdue = followUpService.pendingCount(userId);
        long dueToday = followUpService.dueBetween(userId, dayStart, endOfToday());
        long doneToday = followUpService.doneBetween(userId, dayStart, now);
        long queue = leadService.callQueue(userId, 200).size();

        AgentDaySummary summary = new AgentDaySummary(userId,
                userRepository.findByIdAndDeletedAtIsNull(userId)
                        .map(user -> user.getName()).orElse(null),
                totals.totalCalls(), totals.connected(), totals.talkTimeSeconds() / 60,
                totals.connectedPercent(), dueToday, overdue, doneToday, queue);

        return new MyDayResponse(summary,
                followUpService.overdue(PageRequest.of(0, 20)).getContent(),
                followUpService.today(PageRequest.of(0, 20)).getContent());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('CALL_VIEW')")
    public CallLogResponse get(@PathVariable Long id) {
        return callService.get(id);
    }

    @GetMapping("/by-lead/{leadId}")
    @PreAuthorize("hasAuthority('CALL_VIEW')")
    @Operation(summary = "Calls and recordings for one lead")
    public PageResponse<CallLogResponse> byLead(@PathVariable Long leadId,
                                                @PageableDefault(size = 20) Pageable pageable) {
        return PageResponse.of(callService.forLead(leadId, pageable));
    }

    // ----------------------------------------------------------- recording

    @PostMapping(path = "/{id}/recording", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('CALL_RECORDING_UPLOAD')")
    @Operation(summary = "Upload the phone recording for a logged call",
            description = "Accepts mp3, wav, m4a, ogg and webm. Content is checked by magic bytes, "
                    + "so a renamed executable is rejected.")
    public RecordingResponse uploadRecording(@PathVariable Long id,
                                             @RequestParam("file") MultipartFile file,
                                             @RequestParam(required = false) Integer durationSec,
                                             @RequestParam(defaultValue = "false") boolean consentCaptured) {
        return callService.uploadRecording(id, file, durationSec, consentCaptured);
    }

    @GetMapping("/{id}/recording")
    @PreAuthorize("hasAuthority('CALL_RECORDING_PLAY')")
    @Operation(summary = "Stream or download a recording",
            description = "Permission-checked and written to the audit log, because recordings may "
                    + "contain health information.")
    public ResponseEntity<InputStreamResource> downloadRecording(@PathVariable Long id) {
        FileService.FileContent content = callService.downloadRecording(id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(content.metadata().getMimeType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename(content.metadata().getOriginalName()).build().toString())
                .contentLength(content.metadata().getSizeBytes())
                .body(new InputStreamResource(content.content()));
    }

    @GetMapping("/{id}/recording/meta")
    @PreAuthorize("hasAuthority('CALL_RECORDING_VIEW')")
    public ResponseEntity<RecordingResponse> recordingMeta(@PathVariable Long id) {
        return callService.recordingOf(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @DeleteMapping("/{id}/recording")
    @PreAuthorize("hasAuthority('CALL_RECORDING_DELETE')")
    public ActionResponse deleteRecording(@PathVariable Long id) {
        callService.deleteRecording(id);
        return ActionResponse.ok("Recording deleted");
    }

    private Instant startOfToday() {
        ZoneId zone = ZoneId.systemDefault();
        return LocalDate.now(zone).atStartOfDay(zone).toInstant();
    }

    private Instant endOfToday() {
        ZoneId zone = ZoneId.systemDefault();
        return LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant();
    }
}
