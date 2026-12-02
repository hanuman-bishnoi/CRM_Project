package com.agency.crm.delivery.repository;

import com.agency.crm.delivery.entity.ReturnPickup;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ReturnPickupRepository extends JpaRepository<ReturnPickup, Long> {

    Optional<ReturnPickup> findByIdAndDeletedAtIsNull(Long id);

    List<ReturnPickup> findByOrderIdAndDeletedAtIsNullOrderByCreatedAtDesc(Long orderId);

    Page<ReturnPickup> findByStatusAndDeletedAtIsNullOrderByCreatedAtAsc(ReturnPickup.Status status,
                                                                         Pageable pageable);

    Page<ReturnPickup> findByDeletedAtIsNullOrderByCreatedAtDesc(Pageable pageable);

    long countByStatusAndDeletedAtIsNull(ReturnPickup.Status status);
}
