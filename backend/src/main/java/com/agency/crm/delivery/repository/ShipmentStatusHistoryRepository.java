package com.agency.crm.delivery.repository;

import com.agency.crm.delivery.entity.ShipmentStatusHistory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ShipmentStatusHistoryRepository extends JpaRepository<ShipmentStatusHistory, Long> {

    List<ShipmentStatusHistory> findByShipmentIdAndDeletedAtIsNullOrderByChangedAtDesc(Long shipmentId);
}
