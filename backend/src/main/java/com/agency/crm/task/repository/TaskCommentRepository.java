package com.agency.crm.task.repository;

import com.agency.crm.task.entity.TaskComment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TaskCommentRepository extends JpaRepository<TaskComment, Long> {

    List<TaskComment> findByTaskIdAndDeletedAtIsNullOrderByCreatedAtAsc(Long taskId);

    long countByTaskIdAndDeletedAtIsNull(Long taskId);
}
