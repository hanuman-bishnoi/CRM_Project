package com.agency.crm.telecaller.repository;

import com.agency.crm.telecaller.entity.CallCampaign;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CallCampaignRepository extends JpaRepository<CallCampaign, Long> {

    Optional<CallCampaign> findByIdAndDeletedAtIsNull(Long id);

    Page<CallCampaign> findByDeletedAtIsNullOrderByCreatedAtDesc(Pageable pageable);

    List<CallCampaign> findByStatusAndDeletedAtIsNull(CallCampaign.Status status);

    List<CallCampaign> findByTeamIdAndDeletedAtIsNull(Long teamId);
}
