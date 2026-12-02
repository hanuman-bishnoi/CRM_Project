package com.agency.crm.delivery.repository;

import com.agency.crm.delivery.entity.Shipment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ShipmentRepository extends JpaRepository<Shipment, Long> {

    Optional<Shipment> findByIdAndDeletedAtIsNull(Long id);

    List<Shipment> findByOrderIdAndDeletedAtIsNullOrderByCreatedAtDesc(Long orderId);

    @Query("""
           select s from Shipment s
           where s.deletedAt is null
             and (:status is null or s.status = :status)
             and (:agentId is null or s.agentId = :agentId)
           order by s.createdAt desc
           """)
    Page<Shipment> search(@Param("status") Shipment.Status status,
                          @Param("agentId") Long agentId,
                          Pageable pageable);

    @Query("select s.status, count(s) from Shipment s where s.deletedAt is null group by s.status")
    List<Object[]> countByStatus();

    long countByStatusAndDeletedAtIsNull(Shipment.Status status);

    @Query("""
           select count(s) from Shipment s
           where s.deletedAt is null and s.status = :status and s.deliveredAt between :from and :to
           """)
    long countDeliveredBetween(@Param("from") Instant from, @Param("to") Instant to,
                               @Param("status") Shipment.Status status);

    /** COD cash still to be handed in by agents. */
    @Query("""
           select s from Shipment s
           where s.deletedAt is null and s.status = :delivered
             and s.codAmount > 0 and s.codCollected < s.codAmount
           """)
    List<Shipment> findCodShort(@Param("delivered") Shipment.Status delivered);
}
