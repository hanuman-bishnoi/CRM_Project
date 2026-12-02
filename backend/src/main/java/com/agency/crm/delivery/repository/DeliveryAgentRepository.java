package com.agency.crm.delivery.repository;

import com.agency.crm.delivery.entity.DeliveryAgent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DeliveryAgentRepository extends JpaRepository<DeliveryAgent, Long> {

    Optional<DeliveryAgent> findByIdAndDeletedAtIsNull(Long id);

    Optional<DeliveryAgent> findByUserIdAndDeletedAtIsNull(Long userId);

    List<DeliveryAgent> findByDeletedAtIsNullOrderByNameAsc();

    List<DeliveryAgent> findByActiveTrueAndDeletedAtIsNullOrderByNameAsc();
}
