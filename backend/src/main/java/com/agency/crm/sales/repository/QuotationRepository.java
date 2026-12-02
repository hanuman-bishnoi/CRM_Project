package com.agency.crm.sales.repository;

import com.agency.crm.sales.entity.Quotation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface QuotationRepository extends JpaRepository<Quotation, Long> {

    Optional<Quotation> findByIdAndDeletedAtIsNull(Long id);

    List<Quotation> findByCustomerIdAndDeletedAtIsNullOrderByCreatedAtDesc(Long customerId);

    List<Quotation> findByDealIdAndDeletedAtIsNull(Long dealId);

    @Query("""
           select q from Quotation q
           where q.deletedAt is null
             and (:status is null or q.status = :status)
             and (:ownerIds is null or q.ownerId in :ownerIds)
           order by q.createdAt desc
           """)
    Page<Quotation> search(@Param("status") Quotation.Status status,
                           @Param("ownerIds") List<Long> ownerIds,
                           Pageable pageable);

    long countByStatusAndDeletedAtIsNull(Quotation.Status status);

    /** Nightly job: unanswered quotes past their validity become EXPIRED. */
    @Modifying
    @Query("""
           update Quotation q set q.status = :expired
           where q.deletedAt is null and q.status = :sent and q.validTill < :today
           """)
    int expireOverdue(@Param("today") LocalDate today,
                      @Param("sent") Quotation.Status sent,
                      @Param("expired") Quotation.Status expired);

    default int expireOverdue(LocalDate today) {
        return expireOverdue(today, Quotation.Status.SENT, Quotation.Status.EXPIRED);
    }
}
