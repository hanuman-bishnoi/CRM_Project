package com.agency.crm.lead.service;

import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.DuplicateException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.lead.dto.LeadDtos.CustomFieldRequest;
import com.agency.crm.lead.dto.LeadDtos.CustomFieldResponse;
import com.agency.crm.lead.entity.CustomFieldDef;
import com.agency.crm.lead.entity.CustomFieldValue;
import com.agency.crm.lead.repository.CustomFieldDefRepository;
import com.agency.crm.lead.repository.CustomFieldValueRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** Tenant-defined custom fields: definitions, validation and typed storage. */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class CustomFieldService {

    private final CustomFieldDefRepository defRepository;
    private final CustomFieldValueRepository valueRepository;
    private final ObjectMapper objectMapper;

    public List<CustomFieldResponse> list(String entityType) {
        return defRepository.findByEntityTypeAndDeletedAtIsNullOrderBySortOrderAsc(parseEntityType(entityType))
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public CustomFieldResponse create(CustomFieldRequest request) {
        CustomFieldDef.EntityType entityType = parseEntityType(request.entityType());
        defRepository.findByEntityTypeAndFieldKeyAndDeletedAtIsNull(entityType, request.fieldKey())
                .ifPresent(existing -> {
                    throw new DuplicateException("A field with key " + request.fieldKey()
                            + " already exists for " + entityType);
                });

        CustomFieldDef definition = new CustomFieldDef();
        definition.setEntityType(entityType);
        definition.setFieldKey(request.fieldKey());
        apply(definition, request);
        return toResponse(defRepository.save(definition));
    }

    @Transactional
    public CustomFieldResponse update(Long id, CustomFieldRequest request) {
        CustomFieldDef definition = defRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Custom field", id));
        // The key and entity type are immutable: stored values are keyed on them.
        apply(definition, request);
        return toResponse(defRepository.save(definition));
    }

    @Transactional
    public void delete(Long id) {
        CustomFieldDef definition = defRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Custom field", id));
        definition.softDelete();
        definition.setActive(false);
        defRepository.save(definition);
    }

    private void apply(CustomFieldDef definition, CustomFieldRequest request) {
        CustomFieldDef.FieldType fieldType = parseFieldType(request.fieldType());
        definition.setLabel(request.label().trim());
        definition.setFieldType(fieldType);
        definition.setRequired(request.required());
        definition.setUnique(request.unique());
        definition.setShowInList(request.showInList());
        definition.setSortOrder(request.sortOrder() <= 0 ? 100 : request.sortOrder());
        definition.setActive(request.active());

        if (request.validationRegex() != null && !request.validationRegex().isBlank()) {
            try {
                Pattern.compile(request.validationRegex());
            } catch (PatternSyntaxException ex) {
                throw new BusinessRuleException("INVALID_REGEX", "The validation pattern is not valid");
            }
            definition.setValidationRegex(request.validationRegex());
        } else {
            definition.setValidationRegex(null);
        }

        boolean needsOptions = fieldType == CustomFieldDef.FieldType.SELECT
                || fieldType == CustomFieldDef.FieldType.MULTI_SELECT;
        if (needsOptions) {
            if (request.options() == null || request.options().isEmpty()) {
                throw new BusinessRuleException("OPTIONS_REQUIRED",
                        "Select fields need at least one option");
            }
            definition.setOptions(writeJson(request.options()));
        } else {
            definition.setOptions(null);
        }
    }

    /** Validates and stores the custom field values posted with an entity. */
    @Transactional
    public void saveValues(CustomFieldDef.EntityType entityType, Long entityId, Map<String, Object> values) {
        List<CustomFieldDef> definitions =
                defRepository.findByEntityTypeAndActiveTrueAndDeletedAtIsNullOrderBySortOrderAsc(entityType);
        if (definitions.isEmpty()) {
            return;
        }

        for (CustomFieldDef definition : definitions) {
            Object raw = values == null ? null : values.get(definition.getFieldKey());
            boolean missing = raw == null || String.valueOf(raw).isBlank();

            if (missing) {
                if (definition.isRequired()) {
                    throw new BusinessRuleException("CUSTOM_FIELD_REQUIRED",
                            definition.getLabel() + " is required");
                }
                continue;
            }
            storeValue(definition, entityType, entityId, raw);
        }
    }

    private void storeValue(CustomFieldDef definition, CustomFieldDef.EntityType entityType,
                            Long entityId, Object raw) {
        String text = String.valueOf(raw).trim();

        if (definition.getValidationRegex() != null && !text.matches(definition.getValidationRegex())) {
            throw new BusinessRuleException("CUSTOM_FIELD_FORMAT",
                    definition.getLabel() + " does not match the required format");
        }

        CustomFieldValue value = valueRepository
                .findByFieldIdAndEntityTypeAndEntityIdAndDeletedAtIsNull(
                        definition.getId(), entityType.name(), entityId)
                .orElseGet(CustomFieldValue::new);
        value.setFieldId(definition.getId());
        value.setEntityType(entityType.name());
        value.setEntityId(entityId);
        value.setValueText(null);
        value.setValueNumber(null);
        value.setValueDate(null);
        value.setValueBool(null);
        value.setValueJson(null);

        switch (definition.getFieldType()) {
            case NUMBER, DECIMAL -> {
                try {
                    value.setValueNumber(new BigDecimal(text));
                } catch (NumberFormatException ex) {
                    throw new BusinessRuleException("CUSTOM_FIELD_TYPE",
                            definition.getLabel() + " must be a number");
                }
            }
            case BOOLEAN -> value.setValueBool(Boolean.parseBoolean(text));
            case DATE -> value.setValueDate(parseDate(definition, text));
            case DATETIME -> value.setValueDate(parseInstant(definition, text));
            case MULTI_SELECT -> {
                List<String> options = readOptions(definition);
                List<String> selected = text.contains(",")
                        ? List.of(text.split(",")).stream().map(String::trim).toList()
                        : List.of(text);
                selected.forEach(option -> requireOption(definition, options, option));
                value.setValueJson(writeJson(selected));
                value.setValueText(String.join(",", selected));
            }
            case SELECT -> {
                requireOption(definition, readOptions(definition), text);
                value.setValueText(text);
            }
            default -> {
                if (definition.isUnique()
                        && valueRepository.existsByFieldIdAndValueTextIgnoreCaseAndDeletedAtIsNull(
                                definition.getId(), text)
                        && value.getId() == null) {
                    throw new DuplicateException(definition.getLabel() + " must be unique");
                }
                value.setValueText(text);
            }
        }

        valueRepository.save(value);
    }

    /** Values for one entity, keyed by field key, ready to put on a response DTO. */
    public Map<String, Object> loadValues(CustomFieldDef.EntityType entityType, Long entityId) {
        List<CustomFieldValue> values =
                valueRepository.findByEntityTypeAndEntityIdAndDeletedAtIsNull(entityType.name(), entityId);
        if (values.isEmpty()) {
            return Map.of();
        }
        Map<Long, CustomFieldDef> definitions =
                defRepository.findByEntityTypeAndDeletedAtIsNullOrderBySortOrderAsc(entityType).stream()
                        .collect(java.util.stream.Collectors.toMap(CustomFieldDef::getId, def -> def));

        Map<String, Object> result = new LinkedHashMap<>();
        for (CustomFieldValue value : values) {
            CustomFieldDef definition = definitions.get(value.getFieldId());
            if (definition == null) {
                continue;
            }
            result.put(definition.getFieldKey(), extract(definition, value));
        }
        return result;
    }

    @Transactional
    public void deleteValues(CustomFieldDef.EntityType entityType, Long entityId) {
        valueRepository.deleteForEntity(entityType.name(), entityId);
    }

    private Object extract(CustomFieldDef definition, CustomFieldValue value) {
        return switch (definition.getFieldType()) {
            case NUMBER, DECIMAL -> value.getValueNumber();
            case BOOLEAN -> value.getValueBool();
            case DATE, DATETIME -> value.getValueDate();
            case MULTI_SELECT -> readJsonList(value.getValueJson());
            default -> value.getValueText();
        };
    }

    private void requireOption(CustomFieldDef definition, List<String> options, String candidate) {
        if (!options.contains(candidate)) {
            throw new BusinessRuleException("CUSTOM_FIELD_OPTION",
                    definition.getLabel() + " must be one of: " + String.join(", ", options));
        }
    }

    private Instant parseDate(CustomFieldDef definition, String text) {
        try {
            return LocalDate.parse(text).atStartOfDay(ZoneOffset.UTC).toInstant();
        } catch (RuntimeException ex) {
            throw new BusinessRuleException("CUSTOM_FIELD_TYPE",
                    definition.getLabel() + " must be a date (YYYY-MM-DD)");
        }
    }

    private Instant parseInstant(CustomFieldDef definition, String text) {
        try {
            return Instant.parse(text);
        } catch (RuntimeException ex) {
            return parseDate(definition, text);
        }
    }

    private List<String> readOptions(CustomFieldDef definition) {
        return readJsonList(definition.getOptions());
    }

    private List<String> readJsonList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() {
            });
        } catch (Exception ex) {
            log.warn("Could not read custom field JSON: {}", ex.getMessage());
            return List.of();
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalStateException("Could not serialise custom field options", ex);
        }
    }

    private CustomFieldResponse toResponse(CustomFieldDef definition) {
        return new CustomFieldResponse(definition.getId(), definition.getEntityType().name(),
                definition.getFieldKey(), definition.getLabel(), definition.getFieldType().name(),
                readOptions(definition), definition.isRequired(), definition.isUnique(),
                definition.isShowInList(), definition.getSortOrder(),
                definition.getValidationRegex(), definition.isActive());
    }

    private CustomFieldDef.EntityType parseEntityType(String raw) {
        try {
            return CustomFieldDef.EntityType.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new BusinessRuleException("INVALID_ENTITY_TYPE",
                    "Entity type must be one of LEAD, CUSTOMER, PATIENT, DEAL, ORDER, EMPLOYEE, TASK");
        }
    }

    private CustomFieldDef.FieldType parseFieldType(String raw) {
        try {
            return CustomFieldDef.FieldType.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new BusinessRuleException("INVALID_FIELD_TYPE", "Unsupported field type: " + raw);
        }
    }
}
