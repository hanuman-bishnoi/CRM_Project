package com.agency.crm.sales.repository;

import com.agency.crm.sales.entity.FieldVisit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface FieldVisitRepository extends JpaRepository<FieldVisit, Long> {

    Optional<FieldVisit> findByIdAndDeletedAtIsNull(Long id);

    /** A user can have only one visit checked in at a time. */
    Optional<FieldVisit> findFirstByUserIdAndStatusAndDeletedAtIsNull(Long userId,
                                                                       FieldVisit.Status status);

    @Query("""
           select v from FieldVisit v
           where v.deletedAt is null
             and (:userIds is null or v.userId in :userIds)
             and (:status is null or v.status = :status)
           order by coalesce(v.plannedAt, v.createdAt) desc
           """)
    Page<FieldVisit> search(@Param("userIds") List<Long> userIds,
                            @Param("status") FieldVisit.Status status,
                            Pageable pageable);

    @Query("""
           select count(v) from FieldVisit v
           where v.deletedAt is null and v.userId = :userId and v.status = :completed
             and v.checkOutAt between :from and :to
           """)
    long countCompletedBetween(@Param("userId") Long userId, @Param("from") Instant from,
                               @Param("to") Instant to, @Param("completed") FieldVisit.Status completed);
}
