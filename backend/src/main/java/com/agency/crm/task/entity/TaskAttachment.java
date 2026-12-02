package com.agency.crm.task.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "task_attachments")
@Getter
@Setter
public class TaskAttachment extends TenantEntity {

    @Column(name = "task_id", nullable = false)
    private Long taskId;

    @Column(name = "file_id", nullable = false)
    private Long fileId;

    @Column(name = "caption", length = 200)
    private String caption;
}
