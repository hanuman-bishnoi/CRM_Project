package com.agency.crm.task.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "task_comments")
@Getter
@Setter
public class TaskComment extends TenantEntity {

    @Column(name = "task_id", nullable = false)
    private Long taskId;

    @Column(name = "comment", nullable = false, columnDefinition = "text")
    private String comment;

    /** JSON array of mentioned user ids, which drives the @mention notification. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "mentions", columnDefinition = "jsonb")
    private String mentions;
}
