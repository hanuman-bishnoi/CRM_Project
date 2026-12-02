package com.agency.crm.support.repository;

import com.agency.crm.support.entity.TicketComment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TicketCommentRepository extends JpaRepository<TicketComment, Long> {
    Page<TicketComment> findByTicketIdAndDeletedAtIsNullOrderByCreatedAtAscIdAsc(Long ticketId, Pageable page);
}
