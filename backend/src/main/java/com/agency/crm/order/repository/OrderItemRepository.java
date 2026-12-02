package com.agency.crm.order.repository;

import com.agency.crm.order.entity.OrderItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface OrderItemRepository extends JpaRepository<OrderItem, Long> {

    Optional<OrderItem> findByIdAndDeletedAtIsNull(Long id);

    List<OrderItem> findByOrderIdAndDeletedAtIsNull(Long orderId);

    List<OrderItem> findByBatchIdAndDeletedAtIsNull(Long batchId);

    @Query("select distinct i.medicineId from OrderItem i where i.orderId = :orderId and i.deletedAt is null")
    List<Long> findMedicineIds(@Param("orderId") Long orderId);

    @Modifying
    @Query("delete from OrderItem i where i.orderId = :orderId")
    void deleteByOrderId(@Param("orderId") Long orderId);

    /** Top-selling medicines in a period, for reports. */
    @Query("""
           select i.medicineId, sum(i.quantity), sum(i.lineTotal)
           from OrderItem i
           where i.deletedAt is null and i.createdAt between :from and :to
           group by i.medicineId
           order by sum(i.quantity) desc
           """)
    List<Object[]> topSelling(@Param("from") java.time.Instant from,
                              @Param("to") java.time.Instant to);
}
