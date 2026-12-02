package com.agency.crm.inventory.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "medicine_salts")
@Getter
@Setter
public class MedicineSalt extends TenantEntity {

    @Column(name = "medicine_id", nullable = false)
    private Long medicineId;

    @Column(name = "salt_id", nullable = false)
    private Long saltId;

    @Column(name = "strength", length = 60)
    private String strength;

    public static MedicineSalt of(Long medicineId, Long saltId, String strength) {
        MedicineSalt link = new MedicineSalt();
        link.setMedicineId(medicineId);
        link.setSaltId(saltId);
        link.setStrength(strength);
        return link;
    }
}
