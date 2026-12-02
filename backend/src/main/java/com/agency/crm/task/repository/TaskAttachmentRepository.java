package com.agency.crm.task.repository;

import com.agency.crm.task.entity.TaskAttachment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TaskAttachmentRepository extends JpaRepository<TaskAttachment, Long> {

    List<TaskAttachment> findByTaskIdAndDeletedAtIsNull(Long taskId);

    Optional<TaskAttachment> findByIdAndDeletedAtIsNull(Long id);
}
