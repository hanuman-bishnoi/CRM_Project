package com.agency.crm.inventory.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "warehouses")
@Getter
@Setter
public class Warehouse extends TenantEntity {

    public enum WarehouseType { STORE, WAREHOUSE, COLD_STORAGE, QUARANTINE }

    @Column(name = "code", nullable = false, length = 30)
    private String code;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "warehouse_type", nullable = false, length = 20)
    private WarehouseType warehouseType = WarehouseType.STORE;

    @Column(name = "branch_id")
    private Long branchId;

    @Column(name = "address", length = 300)
    private String address;

    @Column(name = "city", length = 80)
    private String city;

    @Column(name = "state", length = 80)
    private String state;

    @Column(name = "pincode", length = 6)
    private String pincode;

    @Column(name = "incharge_user_id")
    private Long inchargeUserId;

    @Column(name = "drug_license_no", length = 60)
    private String drugLicenseNo;

    @Column(name = "has_cold_chain", nullable = false)
    private boolean coldChain = false;

    @Column(name = "is_default", nullable = false)
    private boolean defaultWarehouse = false;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;
}
