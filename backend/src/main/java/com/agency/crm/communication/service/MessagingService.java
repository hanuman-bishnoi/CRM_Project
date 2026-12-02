package com.agency.crm.communication.service;

import com.agency.crm.auth.entity.User;
import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.DuplicateException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.tenant.Tenant;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.common.tenant.TenantService;
import com.agency.crm.communication.dto.CommunicationDtos.LogMessageRequest;
import com.agency.crm.communication.dto.CommunicationDtos.MessageLogResponse;
import com.agency.crm.communication.dto.CommunicationDtos.RenderRequest;
import com.agency.crm.communication.dto.CommunicationDtos.RenderedMessage;
import com.agency.crm.communication.dto.CommunicationDtos.TemplateRequest;
import com.agency.crm.communication.dto.CommunicationDtos.TemplateResponse;
import com.agency.crm.communication.entity.MessageLog;
import com.agency.crm.communication.entity.MessageTemplate;
import com.agency.crm.communication.repository.MessageLogRepository;
import com.agency.crm.communication.repository.MessageTemplateRepository;
import com.agency.crm.lead.repository.LeadRepository;
import com.agency.crm.patient.repository.PatientRepository;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Message templates and the manual send log (blueprint module 8).
 *
 * <p>V1 has no WhatsApp or SMS API: the server renders the text and hands back
 * a {@code wa.me} link, the agent sends it from their own phone or WhatsApp Web,
 * and the send is recorded here.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class MessagingService {

    private static final Pattern VARIABLE = Pattern.compile("\\{\\{\\s*([a-zA-Z0-9_]+)\\s*}}");

    private final MessageTemplateRepository templateRepository;
    private final MessageLogRepository logRepository;
    private final LeadRepository leadRepository;
    private final PatientRepository patientRepository;
    private final UserRepository userRepository;
    private final TenantService tenantService;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    // ----------------------------------------------------------- templates

    public List<TemplateResponse> templates(boolean activeOnly) {
        List<MessageTemplate> templates = activeOnly
                ? templateRepository.findByActiveTrueAndDeletedAtIsNullOrderByNameAsc()
                : templateRepository.findByDeletedAtIsNullOrderByCategoryAscNameAsc();
        return templates.stream().map(this::toTemplateResponse).toList();
    }

    public TemplateResponse template(Long id) {
        return toTemplateResponse(requireTemplate(id));
    }

    @Transactional
    public TemplateResponse createTemplate(TemplateRequest request) {
        if (templateRepository.existsByNameIgnoreCaseAndDeletedAtIsNull(request.name().trim())) {
            throw new DuplicateException("A template named " + request.name() + " already exists");
        }
        MessageTemplate template = new MessageTemplate();
        applyTemplate(template, request);
        return toTemplateResponse(templateRepository.save(template));
    }

    @Transactional
    public TemplateResponse updateTemplate(Long id, TemplateRequest request) {
        MessageTemplate template = requireTemplate(id);
        applyTemplate(template, request);
        return toTemplateResponse(templateRepository.save(template));
    }

    @Transactional
    public void deleteTemplate(Long id) {
        MessageTemplate template = requireTemplate(id);
        template.softDelete();
        template.setActive(false);
        templateRepository.save(template);
    }

    private void applyTemplate(MessageTemplate template, TemplateRequest request) {
        template.setName(request.name().trim());
        template.setCategory(parseCategory(request.category()));
        template.setChannel(parseChannel(request.channel()));
        template.setSubject(request.subject());
        template.setBody(request.body());
        template.setLanguage(request.language() == null || request.language().isBlank()
                ? "EN" : request.language().trim().toUpperCase());
        template.setActive(request.active());

        // Keep the declared variables in step with what the body actually uses.
        List<String> detected = detectVariables(request.body());
        List<String> declared = request.variables() == null ? List.of() : request.variables();
        List<String> merged = new ArrayList<>(detected);
        declared.stream().filter(variable -> !merged.contains(variable)).forEach(merged::add);
        template.setVariables(writeJson(merged));
    }

    // ------------------------------------------------------------- render

    /**
     * Fills a template for a recipient. Known fields (name, phone, company) are
     * resolved automatically; anything still missing is reported so the UI can
     * ask for it.
     */
    public RenderedMessage render(Long templateId, RenderRequest request) {
        MessageTemplate template = requireTemplate(templateId);

        Map<String, String> values = new HashMap<>();
        Tenant tenant = tenantService.getById(TenantContext.require());
        values.put("company_name", tenant.getName());
        values.put("agent_name", SecurityUtils.currentUser()
                .map(principal -> principal.getName()).orElse(""));

        String phone = resolveRecipient(request, values);
        if (request.variables() != null) {
            values.putAll(request.variables());
        }

        List<String> missing = new ArrayList<>();
        String body = substitute(template.getBody(), values, missing);
        String subject = template.getSubject() == null ? null
                : substitute(template.getSubject(), values, new ArrayList<>());

        String whatsappLink = phone == null || phone.isBlank() ? null
                : "https://wa.me/91" + phone.replaceAll("\\D", "")
                        + "?text=" + URLEncoder.encode(body, StandardCharsets.UTF_8);

        return new RenderedMessage(template.getId(), subject, body, whatsappLink, missing);
    }

    private String resolveRecipient(RenderRequest request, Map<String, String> values) {
        if (request == null || request.recipientType() == null || request.recipientId() == null) {
            return null;
        }
        return switch (request.recipientType().trim().toUpperCase()) {
            case "LEAD" -> leadRepository.findByIdAndDeletedAtIsNull(request.recipientId())
                    .map(lead -> {
                        values.put("lead_name", lead.getName());
                        values.put("name", lead.getName());
                        values.put("city", lead.getCity() == null ? "" : lead.getCity());
                        return lead.getPhone();
                    })
                    .orElse(null);
            case "PATIENT" -> patientRepository.findByIdAndDeletedAtIsNull(request.recipientId())
                    .map(patient -> {
                        values.put("patient_name", patient.getName());
                        values.put("name", patient.getName());
                        return patient.getPhone();
                    })
                    .orElse(null);
            case "EMPLOYEE" -> userRepository.findByIdAndDeletedAtIsNull(request.recipientId())
                    .map(user -> {
                        values.put("name", user.getName());
                        return user.getPhone();
                    })
                    .orElse(null);
            default -> null;
        };
    }

    private String substitute(String text, Map<String, String> values, List<String> missing) {
        Matcher matcher = VARIABLE.matcher(text);
        StringBuilder output = new StringBuilder();
        while (matcher.find()) {
            String key = matcher.group(1);
            String value = values.get(key);
            if (value == null) {
                missing.add(key);
                value = "{{" + key + "}}";
            }
            matcher.appendReplacement(output, Matcher.quoteReplacement(value));
        }
        matcher.appendTail(output);
        return output.toString();
    }

    private List<String> detectVariables(String body) {
        List<String> variables = new ArrayList<>();
        Matcher matcher = VARIABLE.matcher(body == null ? "" : body);
        while (matcher.find()) {
            if (!variables.contains(matcher.group(1))) {
                variables.add(matcher.group(1));
            }
        }
        return variables;
    }

    // --------------------------------------------------------------- log

    /** Records that a message was sent by hand (blueprint module 8). */
    @Transactional
    public MessageLogResponse logMessage(LogMessageRequest request) {
        MessageLog entry = new MessageLog();
        entry.setTemplateId(request.templateId());
        entry.setChannel(parseLogChannel(request.channel()));
        entry.setRecipientType(parseRecipientType(request.recipientType()));
        entry.setRecipientId(request.recipientId());
        entry.setRecipientName(request.recipientName());
        entry.setRecipientPhone(request.recipientPhone());
        entry.setRecipientEmail(request.recipientEmail());
        entry.setSubject(request.subject());
        entry.setBody(request.body());
        entry.setRefType(request.refType());
        entry.setRefId(request.refId());
        entry.setSentBy(SecurityUtils.requireUserId());
        entry.setSentAt(Instant.now());
        entry.setDeliveryNote(request.deliveryNote());

        MessageLog saved = logRepository.save(entry);

        if (request.templateId() != null) {
            templateRepository.incrementUsage(request.templateId());
        }
        auditService.record("MessageLog", saved.getId(), AuditLog.Action.CREATE,
                "Logged a %s message to %s".formatted(saved.getChannel(),
                        saved.getRecipientName() == null ? saved.getRecipientPhone()
                                : saved.getRecipientName()));
        return toLogResponse(saved);
    }

    public Page<MessageLogResponse> logs(String recipientType, Long recipientId, Long sentBy,
                                         Instant from, Instant to, Pageable pageable) {
        Instant start = from == null ? Instant.now().minusSeconds(30L * 86400) : from;
        Instant end = to == null ? Instant.now() : to;
        MessageLog.RecipientType type = recipientType == null || recipientType.isBlank()
                ? null : parseRecipientType(recipientType);
        return logRepository.search(type, recipientId, sentBy, start, end, pageable)
                .map(this::toLogResponse);
    }

    public List<MessageLogResponse> logsFor(String recipientType, Long recipientId) {
        return logRepository
                .findByRecipientTypeAndRecipientIdAndDeletedAtIsNullOrderBySentAtDesc(
                        parseRecipientType(recipientType), recipientId)
                .stream()
                .map(this::toLogResponse)
                .toList();
    }

    // ------------------------------------------------------------ helpers

    private MessageTemplate requireTemplate(Long id) {
        return templateRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Template", id));
    }

    private TemplateResponse toTemplateResponse(MessageTemplate template) {
        return new TemplateResponse(template.getId(), template.getName(),
                template.getCategory().name(), template.getChannel().name(), template.getSubject(),
                template.getBody(), readList(template.getVariables()), template.getLanguage(),
                template.isActive(), template.getUsageCount());
    }

    private MessageLogResponse toLogResponse(MessageLog entry) {
        String templateName = entry.getTemplateId() == null ? null
                : templateRepository.findByIdAndDeletedAtIsNull(entry.getTemplateId())
                        .map(MessageTemplate::getName).orElse(null);
        return new MessageLogResponse(entry.getId(), entry.getTemplateId(), templateName,
                entry.getChannel().name(), entry.getRecipientType().name(), entry.getRecipientId(),
                entry.getRecipientName(), entry.getRecipientPhone(), entry.getSubject(),
                entry.getBody(), entry.getRefType(), entry.getRefId(), entry.getSentBy(),
                userName(entry.getSentBy()), entry.getSentAt(), entry.getDeliveryNote());
    }

    private String userName(Long userId) {
        return userId == null ? null
                : userRepository.findByIdAndDeletedAtIsNull(userId).map(User::getName).orElse(null);
    }

    private MessageTemplate.Category parseCategory(String raw) {
        try {
            return MessageTemplate.Category.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new BusinessRuleException("INVALID_CATEGORY", "Unsupported template category: " + raw);
        }
    }

    private MessageTemplate.Channel parseChannel(String raw) {
        if (raw == null || raw.isBlank()) {
            return MessageTemplate.Channel.WHATSAPP_MANUAL;
        }
        try {
            return MessageTemplate.Channel.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return MessageTemplate.Channel.WHATSAPP_MANUAL;
        }
    }

    private MessageLog.Channel parseLogChannel(String raw) {
        if (raw == null || raw.isBlank()) {
            return MessageLog.Channel.WHATSAPP_MANUAL;
        }
        try {
            return MessageLog.Channel.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return MessageLog.Channel.WHATSAPP_MANUAL;
        }
    }

    private MessageLog.RecipientType parseRecipientType(String raw) {
        try {
            return MessageLog.RecipientType.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException ex) {
            return MessageLog.RecipientType.OTHER;
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return null;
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
}
