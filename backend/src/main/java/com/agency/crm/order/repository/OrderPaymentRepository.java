package com.agency.crm.order.repository;

import com.agency.crm.order.entity.OrderPayment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface OrderPaymentRepository extends JpaRepository<OrderPayment, Long> {

    Optional<OrderPayment> findByIdAndDeletedAtIsNull(Long id);

    List<OrderPayment> findByOrderIdAndDeletedAtIsNullOrderByPaidAtDesc(Long orderId);

    Page<OrderPayment> findByDeletedAtIsNullOrderByPaidAtDesc(Pageable pageable);

    @Query("""
           select coalesce(sum(p.amount), 0) from OrderPayment p
           where p.deletedAt is null and p.orderId = :orderId and p.status = :received
           """)
    BigDecimal totalReceived(@Param("orderId") Long orderId,
                             @Param("received") OrderPayment.Status received);

    default BigDecimal totalReceived(Long orderId) {
        return totalReceived(orderId, OrderPayment.Status.RECEIVED);
    }

    /** Collection split by mode for the MIS (cash / UPI / COD / bank). */
    @Query("""
           select p.mode, coalesce(sum(p.amount), 0), count(p)
           from OrderPayment p
           where p.deletedAt is null and p.status = :received and p.paidAt between :from and :to
           group by p.mode
           """)
    List<Object[]> collectionByMode(@Param("from") Instant from,
                                    @Param("to") Instant to,
                                    @Param("received") OrderPayment.Status received);

    default List<Object[]> collectionByMode(Instant from, Instant to) {
        return collectionByMode(from, to, OrderPayment.Status.RECEIVED);
    }

    @Query("""
           select coalesce(sum(p.amount), 0) from OrderPayment p
           where p.deletedAt is null and p.status = :received and p.paidAt between :from and :to
           """)
    BigDecimal totalCollected(@Param("from") Instant from,
                              @Param("to") Instant to,
                              @Param("received") OrderPayment.Status received);

    default BigDecimal totalCollected(Instant from, Instant to) {
        return totalCollected(from, to, OrderPayment.Status.RECEIVED);
    }
}
