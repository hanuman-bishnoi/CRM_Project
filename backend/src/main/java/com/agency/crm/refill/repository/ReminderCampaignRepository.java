package com.agency.crm.refill.repository;

import com.agency.crm.refill.entity.ReminderCampaign;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ReminderCampaignRepository extends JpaRepository<ReminderCampaign, Long> {

    Optional<ReminderCampaign> findByIdAndDeletedAtIsNull(Long id);

    List<ReminderCampaign> findByDeletedAtIsNullOrderByCreatedAtDesc();
}
