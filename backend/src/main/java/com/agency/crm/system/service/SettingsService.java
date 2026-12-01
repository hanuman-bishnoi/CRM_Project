package com.agency.crm.system.service;

import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.entity.SystemSetting;
import com.agency.crm.system.repository.SystemSettingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

/** Per-tenant settings: lead rules, working hours, GST rates, numbering, compliance toggles. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SettingsService {

    private final SystemSettingRepository settingRepository;
    private final AuditService auditService;

    public Optional<String> find(String key) {
        return settingRepository.findBySettingKeyAndDeletedAtIsNull(key)
                .map(SystemSetting::getSettingValue);
    }

    public String getString(String key, String fallback) {
        return find(key).filter(value -> !value.isBlank()).orElse(fallback);
    }

    public int getInt(String key, int fallback) {
        try {
            return find(key).map(Integer::parseInt).orElse(fallback);
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    public BigDecimal getDecimal(String key, BigDecimal fallback) {
        try {
            return find(key).map(BigDecimal::new).orElse(fallback);
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    public boolean getBoolean(String key, boolean fallback) {
        return find(key).map(Boolean::parseBoolean).orElse(fallback);
    }

    public LocalTime getTime(String key, LocalTime fallback) {
        try {
            return find(key).map(LocalTime::parse).orElse(fallback);
        } catch (RuntimeException ex) {
            return fallback;
        }
    }

    public List<SystemSetting> listAll() {
        return settingRepository.findByDeletedAtIsNullOrderByCategoryAscSettingKeyAsc();
    }

    public List<SystemSetting> listByCategory(String category) {
        return settingRepository.findByCategoryAndDeletedAtIsNullOrderBySettingKeyAsc(category);
    }

    @Transactional
    public SystemSetting update(String key, String value) {
        SystemSetting setting = settingRepository.findBySettingKeyAndDeletedAtIsNull(key)
                .orElseThrow(() -> new NotFoundException("Setting " + key + " not found"));
        if (!setting.isEditable()) {
            throw new BusinessRuleException("SETTING_LOCKED", "Setting " + key + " cannot be changed");
        }
        validateType(setting, value);

        String previous = setting.getSettingValue();
        setting.setSettingValue(value);
        SystemSetting saved = settingRepository.save(setting);

        auditService.recordChange("SystemSetting", saved.getId(), AuditLog.Action.SETTINGS_CHANGE,
                java.util.Map.of("key", key, "value", previous == null ? "" : previous),
                java.util.Map.of("key", key, "value", value));
        return saved;
    }

    @Transactional
    public SystemSetting upsert(String key, String value, SystemSetting.ValueType type,
                                String category, String label) {
        SystemSetting setting = settingRepository.findBySettingKeyAndDeletedAtIsNull(key)
                .orElseGet(SystemSetting::new);
        setting.setSettingKey(key);
        setting.setSettingValue(value);
        setting.setValueType(type);
        setting.setCategory(category);
        setting.setLabel(label);
        return settingRepository.save(setting);
    }

    private void validateType(SystemSetting setting, String value) {
        if (value == null) {
            return;
        }
        try {
            switch (setting.getValueType()) {
                case NUMBER -> new BigDecimal(value);
                case BOOLEAN -> {
                    if (!"true".equalsIgnoreCase(value) && !"false".equalsIgnoreCase(value)) {
                        throw new NumberFormatException("not a boolean");
                    }
                }
                case TIME -> LocalTime.parse(value);
                case DATE -> java.time.LocalDate.parse(value);
                default -> { /* STRING and JSON accept any text */ }
            }
        } catch (RuntimeException ex) {
            throw new BusinessRuleException("SETTING_TYPE_MISMATCH",
                    "Value is not a valid " + setting.getValueType().name().toLowerCase());
        }
    }
}
