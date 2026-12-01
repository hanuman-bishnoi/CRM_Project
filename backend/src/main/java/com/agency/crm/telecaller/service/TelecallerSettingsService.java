package com.agency.crm.telecaller.service;

import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.DuplicateException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.telecaller.dto.TelecallerDtos.DispositionRequest;
import com.agency.crm.telecaller.dto.TelecallerDtos.DispositionResponse;
import com.agency.crm.telecaller.dto.TelecallerDtos.ScriptRequest;
import com.agency.crm.telecaller.dto.TelecallerDtos.ScriptResponse;
import com.agency.crm.telecaller.entity.CallDisposition;
import com.agency.crm.telecaller.entity.CallScript;
import com.agency.crm.telecaller.repository.CallDispositionRepository;
import com.agency.crm.telecaller.repository.CallLogRepository;
import com.agency.crm.telecaller.repository.CallScriptRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Dispositions and call scripts (blueprint screens TC-09, TC-10, TC-14). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TelecallerSettingsService {

    private static final String DEFAULT_COMPLIANCE_NOTE =
            "A telecaller must not suggest medicine or advise a dose. "
            + "Transfer any clinical question to a pharmacist or doctor. "
            + "Tell the customer when a call is being recorded.";

    private final CallDispositionRepository dispositionRepository;
    private final CallScriptRepository scriptRepository;
    private final CallLogRepository callLogRepository;
    private final ObjectMapper objectMapper;

    // ------------------------------------------------------- dispositions

    public List<DispositionResponse> listDispositions(boolean activeOnly) {
        List<CallDisposition> dispositions = activeOnly
                ? dispositionRepository.findByActiveTrueAndDeletedAtIsNullOrderBySortOrderAsc()
                : dispositionRepository.findByDeletedAtIsNullOrderBySortOrderAsc();
        return dispositions.stream().map(this::toDispositionResponse).toList();
    }

    @Transactional
    public DispositionResponse createDisposition(DispositionRequest request) {
        String code = request.code().trim().toUpperCase();
        if (dispositionRepository.existsByCodeAndDeletedAtIsNull(code)) {
            throw new DuplicateException("A disposition with code " + code + " already exists");
        }
        CallDisposition disposition = new CallDisposition();
        disposition.setCode(code);
        applyDisposition(disposition, request);
        return toDispositionResponse(dispositionRepository.save(disposition));
    }

    @Transactional
    public DispositionResponse updateDisposition(Long id, DispositionRequest request) {
        CallDisposition disposition = dispositionRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Disposition", id));
        applyDisposition(disposition, request);
        return toDispositionResponse(dispositionRepository.save(disposition));
    }

    @Transactional
    public void deleteDisposition(Long id) {
        CallDisposition disposition = dispositionRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Disposition", id));
        long used = callLogRepository.countByDispositionIdAndDeletedAtIsNull(id);
        if (used > 0) {
            // Keep history readable: deactivate instead of deleting.
            disposition.setActive(false);
            dispositionRepository.save(disposition);
            return;
        }
        disposition.softDelete();
        dispositionRepository.save(disposition);
    }

    private void applyDisposition(CallDisposition disposition, DispositionRequest request) {
        disposition.setName(request.name().trim());
        disposition.setOutcomeType(parseOutcome(request.outcomeType()));
        disposition.setRequiresFollowUp(request.requiresFollowUp());
        disposition.setMapsToStatusId(request.mapsToStatusId());
        disposition.setSortOrder(request.sortOrder() <= 0 ? 100 : request.sortOrder());
        disposition.setActive(request.active());
    }

    private DispositionResponse toDispositionResponse(CallDisposition disposition) {
        return new DispositionResponse(disposition.getId(), disposition.getName(), disposition.getCode(),
                disposition.getOutcomeType().name(), disposition.isRequiresFollowUp(),
                disposition.getMapsToStatusId(), disposition.getSortOrder(), disposition.isActive(),
                callLogRepository.countByDispositionIdAndDeletedAtIsNull(disposition.getId()));
    }

    // ------------------------------------------------------------- scripts

    public List<ScriptResponse> listScripts(boolean activeOnly) {
        List<CallScript> scripts = activeOnly
                ? scriptRepository.findByActiveTrueAndDeletedAtIsNullOrderByTitleAsc()
                : scriptRepository.findByDeletedAtIsNullOrderByTitleAsc();
        return scripts.stream().map(this::toScriptResponse).toList();
    }

    public ScriptResponse getScript(Long id) {
        return toScriptResponse(scriptRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Call script", id)));
    }

    @Transactional
    public ScriptResponse createScript(ScriptRequest request) {
        CallScript script = new CallScript();
        applyScript(script, request);
        script.setVersionNo(1);
        return toScriptResponse(scriptRepository.save(script));
    }

    @Transactional
    public ScriptResponse updateScript(Long id, ScriptRequest request) {
        CallScript script = scriptRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Call script", id));
        boolean bodyChanged = !request.bodyHtml().equals(script.getBodyHtml());
        applyScript(script, request);
        if (bodyChanged) {
            script.setVersionNo(script.getVersionNo() + 1);
        }
        return toScriptResponse(scriptRepository.save(script));
    }

    @Transactional
    public void deleteScript(Long id) {
        CallScript script = scriptRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Call script", id));
        if (callLogRepository.countByScriptIdAndDeletedAtIsNull(id) > 0) {
            script.setActive(false);
            scriptRepository.save(script);
            return;
        }
        script.softDelete();
        scriptRepository.save(script);
    }

    private void applyScript(CallScript script, ScriptRequest request) {
        script.setTitle(request.title().trim());
        script.setCategory(request.category());
        script.setBodyHtml(sanitize(request.bodyHtml()));
        script.setVariables(writeJson(request.variables()));
        script.setComplianceNote(request.complianceNote() == null || request.complianceNote().isBlank()
                ? DEFAULT_COMPLIANCE_NOTE
                : request.complianceNote());
        script.setActive(request.active());
    }

    /** Strips script and event handlers: scripts render as HTML in the agent panel. */
    private String sanitize(String html) {
        if (html == null) {
            return null;
        }
        return html
                .replaceAll("(?is)<script.*?>.*?</script>", "")
                .replaceAll("(?is)<iframe.*?>.*?</iframe>", "")
                .replaceAll("(?i)\\son\\w+\\s*=\\s*\"[^\"]*\"", "")
                .replaceAll("(?i)\\son\\w+\\s*=\\s*'[^']*'", "")
                .replaceAll("(?i)javascript:", "");
    }

    private ScriptResponse toScriptResponse(CallScript script) {
        return new ScriptResponse(script.getId(), script.getTitle(), script.getCategory(),
                script.getBodyHtml(), readList(script.getVariables()), script.getVersionNo(),
                script.getComplianceNote(), script.isActive(), script.getUpdatedAt());
    }

    private CallDisposition.OutcomeType parseOutcome(String raw) {
        try {
            return CallDisposition.OutcomeType.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new BusinessRuleException("INVALID_OUTCOME",
                    "Outcome type must be POSITIVE, NEUTRAL, NEGATIVE or INVALID");
        }
    }

    private List<String> readList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() {
            });
        } catch (Exception ex) {
            return List.of();
        }
    }

    private String writeJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return null;
        }
    }
}
