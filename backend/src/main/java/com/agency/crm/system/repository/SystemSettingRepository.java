package com.agency.crm.system.repository;

import com.agency.crm.system.entity.SystemSetting;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SystemSettingRepository extends JpaRepository<SystemSetting, Long> {

    Optional<SystemSetting> findBySettingKeyAndDeletedAtIsNull(String settingKey);

    List<SystemSetting> findByCategoryAndDeletedAtIsNullOrderBySettingKeyAsc(String category);

    List<SystemSetting> findByDeletedAtIsNullOrderByCategoryAscSettingKeyAsc();
}
