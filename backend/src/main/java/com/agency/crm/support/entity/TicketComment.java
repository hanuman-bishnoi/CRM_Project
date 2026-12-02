package com.agency.crm.support.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "ticket_comments")
@Getter
@Setter
public class TicketComment extends TenantEntity {

    @Column(name = "ticket_id", nullable = false)
    private Long ticketId;

    @Column(name = "comment", nullable = false, columnDefinition = "text")
    private String comment;

    /** Internal notes are never shown to the customer. */
    @Column(name = "is_internal", nullable = false)
    private boolean internal = false;

    @Column(name = "file_id")
    private Long fileId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "mentions", columnDefinition = "jsonb")
    private String mentions;
}
