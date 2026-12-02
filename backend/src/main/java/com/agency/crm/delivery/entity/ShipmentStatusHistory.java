package com.agency.crm.delivery.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/** Who changed the status, when and from where. This replaces live tracking in V1. */
@Entity
@Table(name = "shipment_status_history")
@Getter
@Setter
public class ShipmentStatusHistory extends TenantEntity {

    @Column(name = "shipment_id", nullable = false)
    private Long shipmentId;

    @Column(name = "from_status", length = 25)
    private String fromStatus;

    @Column(name = "to_status", nullable = false, length = 25)
    private String toStatus;

    @Column(name = "changed_by")
    private Long changedBy;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt = Instant.now();

    @Column(name = "location_note", length = 200)
    private String locationNote;

    @Column(name = "note", length = 400)
    private String note;

    public static ShipmentStatusHistory of(Long shipmentId, String from, String to,
                                           Long changedBy, String locationNote, String note) {
        ShipmentStatusHistory history = new ShipmentStatusHistory();
        history.setShipmentId(shipmentId);
        history.setFromStatus(from);
        history.setToStatus(to);
        history.setChangedBy(changedBy);
        history.setLocationNote(locationNote);
        history.setNote(note);
        return history;
    }
}
