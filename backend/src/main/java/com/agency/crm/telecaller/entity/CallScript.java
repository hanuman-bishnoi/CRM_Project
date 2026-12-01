package com.agency.crm.telecaller.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "call_scripts")
@Getter
@Setter
public class CallScript extends TenantEntity {

    @Column(name = "title", nullable = false, length = 150)
    private String title;

    @Column(name = "category", length = 60)
    private String category;

    @Column(name = "body_html", nullable = false, columnDefinition = "text")
    private String bodyHtml;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "variables", columnDefinition = "jsonb")
    private String variables;

    @Column(name = "version_no", nullable = false)
    private int versionNo = 1;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    /**
     * Pharmacy compliance: a telecaller must not suggest medicine or advise a
     * dose. Shown on the script panel so it is in front of the agent.
     */
    @Column(name = "compliance_note", columnDefinition = "text")
    private String complianceNote;
}
