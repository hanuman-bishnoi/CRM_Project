package com.agency.crm.communication.repository;

import com.agency.crm.communication.entity.MessageLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface MessageLogRepository extends JpaRepository<MessageLog, Long> {

    Page<MessageLog> findByDeletedAtIsNullOrderBySentAtDesc(Pageable pageable);

    List<MessageLog> findByRecipientTypeAndRecipientIdAndDeletedAtIsNullOrderBySentAtDesc(
            MessageLog.RecipientType recipientType, Long recipientId);

    @Query("""
           select m from MessageLog m
           where m.deletedAt is null
             and (:recipientType is null or m.recipientType = :recipientType)
             and (:recipientId is null or m.recipientId = :recipientId)
             and (:sentBy is null or m.sentBy = :sentBy)
             and m.sentAt between :from and :to
           order by m.sentAt desc
           """)
    Page<MessageLog> search(@Param("recipientType") MessageLog.RecipientType recipientType,
                            @Param("recipientId") Long recipientId,
                            @Param("sentBy") Long sentBy,
                            @Param("from") Instant from,
                            @Param("to") Instant to,
                            Pageable pageable);

    long countBySentByAndSentAtBetweenAndDeletedAtIsNull(Long sentBy, Instant from, Instant to);
}
