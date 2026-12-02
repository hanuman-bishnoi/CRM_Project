package com.agency.crm.order.repository;

import com.agency.crm.order.entity.Order;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long>,
        JpaSpecificationExecutor<Order> {

    Optional<Order> findByIdAndDeletedAtIsNull(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where o.id = :id and o.deletedAt is null")
    Optional<Order> findByIdForRefund(@Param("id") Long id);

    Optional<Order> findByOrderNoAndDeletedAtIsNull(String orderNo);

    Page<Order> findByPatientIdAndDeletedAtIsNullOrderByCreatedAtDesc(Long patientId, Pageable pageable);

    List<Order> findByStatusAndDeletedAtIsNull(Order.Status status);

    long countByStatusAndDeletedAtIsNull(Order.Status status);

    long countByPatientIdAndDeletedAtIsNull(Long patientId);

    @Query("""
            select count(o) from Order o where o.patientId = :patientId and o.couponId = :couponId
            and o.deletedAt is null
            """)
    long countCouponRedemptions(@Param("patientId") Long patientId, @Param("couponId") Long couponId);

    @Query("""
            select count(o) from Order o where o.patientId = :patientId and o.deletedAt is null
              and o.status <> :cancelled and o.id <> :excludedOrderId
            """)
    long countPriorOrders(@Param("patientId") Long patientId, @Param("cancelled") Order.Status cancelled,
                          @Param("excludedOrderId") Long excludedOrderId);

    @Query("""
           select count(o) from Order o
           where o.deletedAt is null and o.createdAt between :from and :to
           """)
    long countCreatedBetween(@Param("from") Instant from, @Param("to") Instant to);

    @Query("""
           select coalesce(sum(o.total), 0) from Order o
           where o.deletedAt is null and o.status <> :cancelled
             and o.createdAt between :from and :to
           """)
    BigDecimal sumValueBetween(@Param("from") Instant from,
                               @Param("to") Instant to,
                               @Param("cancelled") Order.Status cancelled);

    default BigDecimal sumValueBetween(Instant from, Instant to) {
        return sumValueBetween(from, to, Order.Status.CANCELLED);
    }

    @Query("""
           select o.status, count(o) from Order o
           where o.deletedAt is null and o.createdAt between :from and :to
           group by o.status
           """)
    List<Object[]> countByStatusBetween(@Param("from") Instant from, @Param("to") Instant to);

    @Query("""
           select coalesce(sum(o.dueAmount), 0) from Order o
           where o.deletedAt is null and o.paymentStatus in :statuses
           """)
    BigDecimal totalOutstanding(@Param("statuses") List<Order.PaymentStatus> statuses);

    @Query("""
           select o from Order o
           where o.deletedAt is null and o.paymentStatus in :statuses
           order by o.createdAt asc
           """)
    Page<Order> findPendingPayments(@Param("statuses") List<Order.PaymentStatus> statuses,
                                    Pageable pageable);

    /** Batch recall: every order that contains a given batch. */
    @Query("""
           select distinct o from Order o
           where o.deletedAt is null
             and o.id in (select i.orderId from OrderItem i where i.batchId = :batchId)
           """)
    List<Order> findByBatch(@Param("batchId") Long batchId);

    @Query("""
           select count(o) from Order o
           where o.deletedAt is null and o.createdBy = :userId and o.createdAt between :from and :to
           """)
    long countCreatedByUserBetween(@Param("userId") Long userId,
                                   @Param("from") Instant from,
                                   @Param("to") Instant to);

    @Query("""
           select coalesce(sum(o.total), 0) from Order o
           where o.deletedAt is null and o.createdBy = :userId
             and o.status <> :cancelled and o.createdAt between :from and :to
           """)
    BigDecimal sumValueByUserBetween(@Param("userId") Long userId,
                                     @Param("from") Instant from,
                                     @Param("to") Instant to,
                                     @Param("cancelled") Order.Status cancelled);
}
