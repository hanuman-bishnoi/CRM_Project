package com.agency.crm.sales.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/** Products and services quoted on the sales side (not pharmacy stock). */
@Entity
@Table(name = "products")
@Getter
@Setter
public class Product extends TenantEntity {

    public enum ProductType { SERVICE, GOODS, SUBSCRIPTION }

    @Column(name = "sku", nullable = false, length = 60)
    private String sku;

    @Column(name = "name", nullable = false, length = 180)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "product_type", nullable = false, length = 20)
    private ProductType productType = ProductType.SERVICE;

    @Column(name = "description", columnDefinition = "text")
    private String description;

    @Column(name = "unit", nullable = false, length = 20)
    private String unit = "NOS";

    @Column(name = "price", nullable = false, precision = 14, scale = 2)
    private BigDecimal price = BigDecimal.ZERO;

    @Column(name = "gst_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal gstRate = BigDecimal.ZERO;

    @Column(name = "hsn_sac", length = 10)
    private String hsnSac;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;
}
