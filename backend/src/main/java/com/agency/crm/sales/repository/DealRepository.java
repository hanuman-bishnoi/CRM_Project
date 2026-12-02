package com.agency.crm.sales.repository;

import com.agency.crm.sales.entity.Deal;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface DealRepository extends JpaRepository<Deal, Long>, JpaSpecificationExecutor<Deal> {

    Optional<Deal> findByIdAndDeletedAtIsNull(Long id);

    List<Deal> findByCustomerIdAndDeletedAtIsNullOrderByCreatedAtDesc(Long customerId);

    /** Kanban column contents, scoped by the caller's visible owners. */
    @Query("""
           select d from Deal d
           where d.deletedAt is null and d.pipelineId = :pipelineId and d.status = :open
             and (:ownerIds is null or d.ownerId in :ownerIds)
           order by d.expectedCloseOn asc nulls last, d.value desc
           """)
    List<Deal> findBoard(@Param("pipelineId") Long pipelineId,
                         @Param("ownerIds") List<Long> ownerIds,
                         @Param("open") Deal.Status open);

    default List<Deal> findOpenBoard(Long pipelineId, List<Long> ownerIds) {
        return findBoard(pipelineId, ownerIds, Deal.Status.OPEN);
    }

    @Query("""
           select coalesce(sum(d.value), 0) from Deal d
           where d.deletedAt is null and d.status = :open
             and (:ownerIds is null or d.ownerId in :ownerIds)
           """)
    BigDecimal openPipelineValue(@Param("ownerIds") List<Long> ownerIds,
                                 @Param("open") Deal.Status open);

    @Query("""
           select count(d) from Deal d
           where d.deletedAt is null and d.status = :won and d.closedAt between :from and :to
             and (:ownerIds is null or d.ownerId in :ownerIds)
           """)
    long countWonBetween(@Param("from") Instant from, @Param("to") Instant to,
                         @Param("ownerIds") List<Long> ownerIds, @Param("won") Deal.Status won);

    @Query("""
           select coalesce(sum(d.value), 0) from Deal d
           where d.deletedAt is null and d.status = :won and d.closedAt between :from and :to
             and (:ownerIds is null or d.ownerId in :ownerIds)
           """)
    BigDecimal sumWonBetween(@Param("from") Instant from, @Param("to") Instant to,
                             @Param("ownerIds") List<Long> ownerIds, @Param("won") Deal.Status won);

    @Query("""
           select d from Deal d
           where d.deletedAt is null and d.status = :open
             and d.expectedCloseOn between :from and :to
             and (:ownerIds is null or d.ownerId in :ownerIds)
           order by d.expectedCloseOn asc
           """)
    List<Deal> findClosingBetween(@Param("from") LocalDate from, @Param("to") LocalDate to,
                                  @Param("ownerIds") List<Long> ownerIds,
                                  @Param("open") Deal.Status open);

    @Query("""
           select d.stageId, count(d), coalesce(sum(d.value), 0) from Deal d
           where d.deletedAt is null and d.status = :open and d.pipelineId = :pipelineId
             and (:ownerIds is null or d.ownerId in :ownerIds)
           group by d.stageId
           """)
    List<Object[]> stageTotals(@Param("pipelineId") Long pipelineId,
                               @Param("ownerIds") List<Long> ownerIds,
                               @Param("open") Deal.Status open);
}
