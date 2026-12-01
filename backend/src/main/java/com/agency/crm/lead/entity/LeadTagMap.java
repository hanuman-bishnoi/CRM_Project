package com.agency.crm.lead.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "lead_tag_map")
@Getter
@Setter
public class LeadTagMap extends TenantEntity {

    @Column(name = "lead_id", nullable = false)
    private Long leadId;

    @Column(name = "tag_id", nullable = false)
    private Long tagId;

    public static LeadTagMap of(Long leadId, Long tagId) {
        LeadTagMap map = new LeadTagMap();
        map.setLeadId(leadId);
        map.setTagId(tagId);
        return map;
    }
}
