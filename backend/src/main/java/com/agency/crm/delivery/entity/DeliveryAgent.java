package com.agency.crm.delivery.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/** An in-house delivery person or an outside courier, entered by hand in V1. */
@Entity
@Table(name = "delivery_agents")
@Getter
@Setter
public class DeliveryAgent extends TenantEntity {

    public enum AgentType { IN_HOUSE, COURIER, THIRD_PARTY }

    @Enumerated(EnumType.STRING)
    @Column(name = "agent_type", nullable = false, length = 20)
    private AgentType agentType = AgentType.IN_HOUSE;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "employee_id")
    private Long employeeId;

    @Column(name = "courier_company", length = 150)
    private String courierCompany;

    @Column(name = "phone", length = 20)
    private String phone;

    @Column(name = "alt_phone", length = 20)
    private String altPhone;

    @Column(name = "vehicle_type", length = 30)
    private String vehicleType;

    @Column(name = "vehicle_number", length = 20)
    private String vehicleNumber;

    @Column(name = "license_no", length = 40)
    private String licenseNo;

    @Column(name = "service_areas", length = 400)
    private String serviceAreas;

    @Column(name = "branch_id")
    private Long branchId;

    @Column(name = "can_collect_cod", nullable = false)
    private boolean canCollectCod = true;

    @Column(name = "cod_limit", precision = 12, scale = 2)
    private BigDecimal codLimit = BigDecimal.ZERO;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;
}
