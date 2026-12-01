package com.agency.crm.telecaller.repository;

import com.agency.crm.telecaller.entity.CampaignLead;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CampaignLeadRepository extends JpaRepository<CampaignLead, Long> {

    Optional<CampaignLead> findByCampaignIdAndLeadIdAndDeletedAtIsNull(Long campaignId, Long leadId);

    Page<CampaignLead> findByCampaignIdAndDeletedAtIsNull(Long campaignId, Pageable pageable);

    List<CampaignLead> findByCampaignIdAndAssignedToAndStatusAndDeletedAtIsNull(
            Long campaignId, Long assignedTo, CampaignLead.Status status);

    boolean existsByCampaignIdAndLeadIdAndDeletedAtIsNull(Long campaignId, Long leadId);

    long countByCampaignIdAndDeletedAtIsNull(Long campaignId);

    long countByCampaignIdAndStatusAndDeletedAtIsNull(Long campaignId, CampaignLead.Status status);

    /** Per-agent progress table on the campaign detail screen. */
    @Query("""
           select cl.assignedTo,
                  count(cl),
                  sum(case when cl.status = :called then 1 else 0 end),
                  sum(case when cl.status = :connected then 1 else 0 end)
           from CampaignLead cl
           where cl.campaignId = :campaignId and cl.deletedAt is null
           group by cl.assignedTo
           """)
    List<Object[]> progressPerAgent(@Param("campaignId") Long campaignId,
                                    @Param("called") CampaignLead.Status called,
                                    @Param("connected") CampaignLead.Status connected);

    default List<Object[]> progressPerAgent(Long campaignId) {
        return progressPerAgent(campaignId, CampaignLead.Status.CALLED, CampaignLead.Status.CONNECTED);
    }

    @Query("select cl.leadId from CampaignLead cl where cl.campaignId = :campaignId and cl.deletedAt is null")
    List<Long> findLeadIds(@Param("campaignId") Long campaignId);
}
