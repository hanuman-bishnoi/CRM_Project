package com.agency.crm.support.repository;

import com.agency.crm.support.entity.SupportTicket;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SupportTicketRepository extends JpaRepository<SupportTicket, Long>,
        JpaSpecificationExecutor<SupportTicket> {
    Optional<SupportTicket> findByIdAndDeletedAtIsNull(Long id);

    List<SupportTicket> findBySlaDueAtLessThanEqualAndSlaBreachedFalseAndStatusNotInAndDeletedAtIsNull(
            Instant cutoff, Collection<SupportTicket.Status> terminalStatuses);
}
