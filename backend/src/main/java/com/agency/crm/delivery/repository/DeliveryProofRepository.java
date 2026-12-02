package com.agency.crm.delivery.repository;

import com.agency.crm.delivery.entity.DeliveryProof;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DeliveryProofRepository extends JpaRepository<DeliveryProof, Long> {

    List<DeliveryProof> findByShipmentIdAndDeletedAtIsNullOrderByCapturedAtDesc(Long shipmentId);

    boolean existsByShipmentIdAndDeletedAtIsNull(Long shipmentId);
}
