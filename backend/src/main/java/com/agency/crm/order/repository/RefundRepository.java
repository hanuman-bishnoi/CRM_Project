package com.agency.crm.order.repository;

import com.agency.crm.order.entity.Refund;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface RefundRepository extends JpaRepository<Refund, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Refund r where r.id = :id and r.deletedAt is null")
    Optional<Refund> findByIdForUpdate(@Param("id") Long id);

    List<Refund> findByOrderIdAndDeletedAtIsNullOrderByCreatedAtDesc(Long orderId);

    Page<Refund> findByStatusAndDeletedAtIsNullOrderByCreatedAtAsc(Refund.Status status,
                                                                    Pageable pageable);

    Page<Refund> findByDeletedAtIsNullOrderByCreatedAtDesc(Pageable pageable);

    @Query("""
           select coalesce(sum(r.amount), 0) from Refund r
           where r.deletedAt is null and r.status = :processed
             and r.processedAt between :from and :to
           """)
    BigDecimal totalProcessed(@Param("from") Instant from,
                              @Param("to") Instant to,
                              @Param("processed") Refund.Status processed);

    default BigDecimal totalProcessed(Instant from, Instant to) {
        return totalProcessed(from, to, Refund.Status.PROCESSED);
    }

    long countByStatusAndDeletedAtIsNull(Refund.Status status);

    @Query("""
           select coalesce(sum(r.amount), 0) from Refund r
           where r.deletedAt is null and r.orderId = :orderId
             and r.status in :statuses
           """)
    BigDecimal totalForOrder(@Param("orderId") Long orderId,
                             @Param("statuses") List<Refund.Status> statuses);
}
