package com.agency.crm.telecaller.service;

import com.agency.crm.auth.entity.User;
import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.security.DataScopeResolver;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.lead.dto.LeadDtos.ChangeStatusRequest;
import com.agency.crm.lead.entity.Lead;
import com.agency.crm.lead.entity.LeadActivity;
import com.agency.crm.lead.service.LeadService;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.entity.FileUpload;
import com.agency.crm.system.service.AuditService;
import com.agency.crm.system.service.FileService;
import com.agency.crm.telecaller.dto.TelecallerDtos.CallLogResponse;
import com.agency.crm.telecaller.dto.TelecallerDtos.CallTotals;
import com.agency.crm.telecaller.dto.TelecallerDtos.LogCallRequest;
import com.agency.crm.telecaller.dto.TelecallerDtos.RecordingResponse;
import com.agency.crm.telecaller.entity.CallDisposition;
import com.agency.crm.telecaller.entity.CallLog;
import com.agency.crm.telecaller.entity.CallRecording;
import com.agency.crm.telecaller.entity.CampaignLead;
import com.agency.crm.telecaller.repository.CallDispositionRepository;
import com.agency.crm.telecaller.repository.CallLogRepository;
import com.agency.crm.telecaller.repository.CallRecordingRepository;
import com.agency.crm.telecaller.repository.CampaignLeadRepository;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Call logging and recording upload (blueprint module 4).
 *
 * <p>The call itself happens on the agent's phone. This service records what
 * happened, keeps the lead timeline in step, and stores the recording file the
 * agent uploads afterwards.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class CallService {

    private final CallLogRepository callLogRepository;
    private final CallRecordingRepository recordingRepository;
    private final CallDispositionRepository dispositionRepository;
    private final CampaignLeadRepository campaignLeadRepository;
    private final UserRepository userRepository;
    private final LeadService leadService;
    private final FollowUpService followUpService;
    private final FileService fileService;
    private final DataScopeResolver dataScopeResolver;
    private final AuditService auditService;

    @Transactional
    public CallLogResponse logCall(LogCallRequest request) {
        if (request.leadId() == null && request.patientId() == null) {
            throw new BusinessRuleException("CALL_TARGET_REQUIRED",
                    "A call must be linked to a lead or a patient");
        }

        Long userId = SecurityUtils.requireUserId();
        Lead lead = null;
        if (request.leadId() != null) {
            lead = leadService.getEntity(request.leadId());
            dataScopeResolver.assertCanAccessOwner(lead.getAssignedTo());
        }

        CallLog.Status status = parseStatus(request.status());
        CallDisposition disposition = null;
        if (request.dispositionId() != null) {
            disposition = dispositionRepository.findByIdAndDeletedAtIsNull(request.dispositionId())
                    .orElseThrow(() -> new NotFoundException("Disposition", request.dispositionId()));
        }

        int durationSec = resolveDuration(request, status);

        CallLog callLog = new CallLog();
        callLog.setLeadId(request.leadId());
        callLog.setPatientId(request.patientId());
        callLog.setUserId(userId);
        callLog.setDirection(parseDirection(request.direction()));
        callLog.setToNumber(request.toNumber() != null ? request.toNumber()
                : lead != null ? lead.getPhone() : null);
        callLog.setStartedAt(request.startedAt());
        callLog.setEndedAt(request.endedAt() != null ? request.endedAt()
                : request.startedAt().plusSeconds(durationSec));
        callLog.setDurationSec(durationSec);
        callLog.setStatus(status);
        callLog.setDispositionId(request.dispositionId());
        callLog.setNotes(request.notes());
        callLog.setCampaignId(request.campaignId());
        callLog.setScriptId(request.scriptId());

        CallLog saved = callLogRepository.save(callLog);

        if (lead != null) {
            leadService.recordContact(lead.getId(), request.startedAt());
            leadService.addActivity(lead.getId(), LeadActivity.ActivityType.CALL_LOGGED,
                    "Call logged: " + status.name().replace('_', ' ').toLowerCase()
                            + (disposition == null ? "" : " - " + disposition.getName()),
                    request.notes(), "CALL_LOG", saved.getId());

            applyDispositionToLead(lead, disposition, request.newLeadStatusId());
        }

        if (request.nextFollowUpAt() != null) {
            followUpService.scheduleFrom(saved, request.nextFollowUpAt(), request.followUpPurpose());
        } else if (disposition != null && disposition.isRequiresFollowUp()) {
            log.debug("Disposition {} normally needs a follow-up but none was given", disposition.getCode());
        }

        updateCampaignProgress(request.campaignId(), request.leadId(), saved, status);

        return toResponse(saved);
    }

    private void applyDispositionToLead(Lead lead, CallDisposition disposition, Long explicitStatusId) {
        Long targetStatusId = explicitStatusId != null ? explicitStatusId
                : disposition != null ? disposition.getMapsToStatusId() : null;
        if (targetStatusId == null || targetStatusId.equals(lead.getStatusId())) {
            return;
        }
        try {
            leadService.changeStatus(lead.getId(), new ChangeStatusRequest(targetStatusId,
                    disposition == null ? "Updated after call" : "Call outcome: " + disposition.getName()));
        } catch (BusinessRuleException ex) {
            // A reason-required or closed-lead rule should not lose the call log.
            log.info("Lead {} status not changed after call: {}", lead.getId(), ex.getMessage());
        }
    }

    private void updateCampaignProgress(Long campaignId, Long leadId, CallLog callLog, CallLog.Status status) {
        if (campaignId == null || leadId == null) {
            return;
        }
        campaignLeadRepository.findByCampaignIdAndLeadIdAndDeletedAtIsNull(campaignId, leadId)
                .ifPresent(entry -> {
                    entry.setAttempts(entry.getAttempts() + 1);
                    entry.setLastCallId(callLog.getId());
                    entry.setLastAttemptAt(callLog.getStartedAt());
                    entry.setStatus(status == CallLog.Status.CONNECTED
                            ? CampaignLead.Status.CONNECTED
                            : CampaignLead.Status.CALLED);
                    campaignLeadRepository.save(entry);
                });
    }

    private int resolveDuration(LogCallRequest request, CallLog.Status status) {
        if (request.durationSec() != null) {
            return Math.max(0, request.durationSec());
        }
        if (request.endedAt() != null) {
            long seconds = Duration.between(request.startedAt(), request.endedAt()).getSeconds();
            return (int) Math.max(0, seconds);
        }
        return status == CallLog.Status.CONNECTED ? 0 : 0;
    }

    // ------------------------------------------------------------ recording

    @Transactional
    public RecordingResponse uploadRecording(Long callLogId, MultipartFile file,
                                             Integer durationSec, boolean consentCaptured) {
        CallLog callLog = getEntity(callLogId);
        dataScopeResolver.assertCanAccessOwner(callLog.getUserId());
        if (!consentCaptured) {
            throw new BusinessRuleException("RECORDING_CONSENT_REQUIRED", "Confirm the patient's recording consent before uploading");
        }
        if (!callLog.getUserId().equals(SecurityUtils.requireUserId())
                && !SecurityUtils.hasPermission("CALL_RECORDING_UPLOAD")) {
            throw new BusinessRuleException("NOT_YOUR_CALL",
                    "You can only attach a recording to your own call");
        }
        if (callLog.getRecordingId() != null) {
            throw new BusinessRuleException("RECORDING_EXISTS",
                    "This call already has a recording. Delete it first to replace it.");
        }

        FileUpload stored = fileService.upload(file, FileUpload.Category.RECORDING, "CALL_LOG", callLogId);

        CallRecording recording = new CallRecording();
        recording.setFileId(stored.getId());
        recording.setOriginalName(stored.getOriginalName());
        recording.setMimeType(stored.getMimeType());
        recording.setSizeBytes(stored.getSizeBytes());
        recording.setDurationSec(durationSec);
        recording.setChecksumSha256(stored.getChecksumSha256());
        recording.setUploadedBy(SecurityUtils.currentUserId());
        recording.setConsentCaptured(consentCaptured);
        CallRecording savedRecording = recordingRepository.save(recording);

        callLog.setRecordingId(savedRecording.getId());
        if (durationSec != null && callLog.getDurationSec() == 0) {
            callLog.setDurationSec(durationSec);
        }
        callLogRepository.save(callLog);

        auditService.recordSensitive("CallRecording", savedRecording.getId(), AuditLog.Action.CREATE,
                "Uploaded recording for call " + callLogId);
        return toRecordingResponse(savedRecording);
    }

    /** Streams the recording bytes after checking the permission and data scope. */
    @Transactional
    public FileService.FileContent downloadRecording(Long callLogId) {
        CallLog callLog = getEntity(callLogId);
        if (callLog.getRecordingId() == null) {
            throw new NotFoundException("This call has no recording");
        }
        SecurityUtils.requirePermission("CALL_RECORDING_PLAY");
        dataScopeResolver.assertCanAccessOwner(callLog.getUserId());

        CallRecording recording = recordingRepository.findByIdAndDeletedAtIsNull(callLog.getRecordingId())
                .orElseThrow(() -> new NotFoundException("Recording", callLog.getRecordingId()));
        return fileService.download(recording.getFileId());
    }

    @Transactional
    public void deleteRecording(Long callLogId) {
        SecurityUtils.requirePermission("CALL_RECORDING_DELETE");
        CallLog callLog = getEntity(callLogId);
        dataScopeResolver.assertCanAccessOwner(callLog.getUserId());
        if (callLog.getRecordingId() == null) {
            return;
        }
        CallRecording recording = recordingRepository.findByIdAndDeletedAtIsNull(callLog.getRecordingId())
                .orElse(null);
        callLog.setRecordingId(null);
        callLogRepository.save(callLog);

        if (recording != null) {
            recording.softDelete();
            recordingRepository.save(recording);
            fileService.softDelete(recording.getFileId());
            auditService.recordSensitive("CallRecording", recording.getId(), AuditLog.Action.DELETE,
                    "Deleted recording for call " + callLogId);
        }
    }

    public Optional<RecordingResponse> recordingOf(Long callLogId) {
        CallLog callLog = getEntity(callLogId);
        dataScopeResolver.assertCanAccessOwner(callLog.getUserId());
        if (callLog.getRecordingId() == null) {
            return Optional.empty();
        }
        return recordingRepository.findByIdAndDeletedAtIsNull(callLog.getRecordingId())
                .map(this::toRecordingResponse);
    }

    // ------------------------------------------------------------- queries

    public CallLog getEntity(Long id) {
        return callLogRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Call log", id));
    }

    public CallLogResponse get(Long id) {
        CallLog callLog = getEntity(id);
        dataScopeResolver.assertCanAccessOwner(callLog.getUserId());
        return toResponse(callLog);
    }

    public Page<CallLogResponse> search(Long leadId, Long patientId, Long userId, Long dispositionId,
                                        CallLog.Status status, Instant from, Instant to,
                                        Pageable pageable) {
        Specification<CallLog> specification = (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(builder.isNull(root.get("deletedAt")));

            if (userId != null) {
                dataScopeResolver.assertCanAccessOwner(userId);
                predicates.add(builder.equal(root.get("userId"), userId));
            } else {
                dataScopeResolver.visibleUserIds().ifPresent(ids ->
                        predicates.add(ids.isEmpty() ? builder.disjunction() : root.get("userId").in(ids)));
            }
            if (leadId != null) {
                predicates.add(builder.equal(root.get("leadId"), leadId));
            }
            if (patientId != null) {
                predicates.add(builder.equal(root.get("patientId"), patientId));
            }
            if (dispositionId != null) {
                predicates.add(builder.equal(root.get("dispositionId"), dispositionId));
            }
            if (status != null) {
                predicates.add(builder.equal(root.get("status"), status));
            }
            if (from != null) {
                predicates.add(builder.greaterThanOrEqualTo(root.get("startedAt"), from));
            }
            if (to != null) {
                predicates.add(builder.lessThanOrEqualTo(root.get("startedAt"), to));
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };

        return callLogRepository.findAll(specification, pageable).map(this::toResponse);
    }

    /** Totals strip above the call log list. */
    public CallTotals totals(Long userId, Instant from, Instant to) {
        Long target = userId == null ? SecurityUtils.requireUserId() : userId;
        dataScopeResolver.assertCanAccessOwner(target);

        long calls = callLogRepository.countByUserBetween(target, from, to);
        long connected = callLogRepository.countConnectedByUserBetween(target, from, to);
        long talkTime = callLogRepository.sumDurationByUserBetween(target, from, to);
        double percent = calls == 0 ? 0 : Math.round(connected * 1000.0 / calls) / 10.0;
        return new CallTotals(calls, connected, talkTime, percent);
    }

    public Page<CallLogResponse> forLead(Long leadId, Pageable pageable) {
        Lead lead = leadService.getEntity(leadId);
        dataScopeResolver.assertCanAccessOwner(lead.getAssignedTo());
        return callLogRepository.findByLeadIdAndDeletedAtIsNullOrderByStartedAtDesc(leadId, pageable)
                .map(this::toResponse);
    }

    // ------------------------------------------------------------- mapping

    private CallLogResponse toResponse(CallLog callLog) {
        String leadName = callLog.getLeadId() == null ? null
                : leadRepositorySafeName(callLog.getLeadId());
        String dispositionName = callLog.getDispositionId() == null ? null
                : dispositionRepository.findByIdAndDeletedAtIsNull(callLog.getDispositionId())
                        .map(CallDisposition::getName).orElse(null);

        return new CallLogResponse(callLog.getId(), callLog.getLeadId(), leadName, callLog.getPatientId(),
                callLog.getUserId(), userName(callLog.getUserId()), callLog.getDirection().name(),
                callLog.getFromNumber(), callLog.getToNumber(), callLog.getStartedAt(), callLog.getEndedAt(),
                callLog.getDurationSec(), callLog.getStatus().name(), callLog.getDispositionId(),
                dispositionName, callLog.getNotes(), callLog.getRecordingId(),
                callLog.getRecordingId() != null, callLog.getCampaignId(), callLog.getCreatedAt());
    }

    private RecordingResponse toRecordingResponse(CallRecording recording) {
        return new RecordingResponse(recording.getId(), recording.getFileId(), recording.getOriginalName(),
                recording.getMimeType(), recording.getSizeBytes(), recording.getDurationSec(),
                recording.isConsentCaptured(), recording.getUploadedAt(),
                userName(recording.getUploadedBy()));
    }

    private String leadRepositorySafeName(Long leadId) {
        try {
            return leadService.getEntity(leadId).getName();
        } catch (NotFoundException ex) {
            return null;
        }
    }

    private String userName(Long userId) {
        return userId == null ? null
                : userRepository.findByIdAndDeletedAtIsNull(userId).map(User::getName).orElse(null);
    }

    private CallLog.Status parseStatus(String raw) {
        try {
            return CallLog.Status.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new BusinessRuleException("INVALID_CALL_STATUS",
                    "Status must be CONNECTED, NOT_REACHABLE, BUSY, NO_ANSWER, SWITCHED_OFF or WRONG_NUMBER");
        }
    }

    private CallLog.Direction parseDirection(String raw) {
        if (raw == null || raw.isBlank()) {
            return CallLog.Direction.OUTBOUND;
        }
        try {
            return CallLog.Direction.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return CallLog.Direction.OUTBOUND;
        }
    }

    /** Used by the DSR and MIS jobs. */
    public long callsToday(Long userId, Instant dayStart, Instant dayEnd) {
        return callLogRepository.countByUserBetween(userId, dayStart, dayEnd);
    }
}
