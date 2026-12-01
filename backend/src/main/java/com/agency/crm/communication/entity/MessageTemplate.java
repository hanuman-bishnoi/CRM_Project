package com.agency.crm.communication.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Text templates the staff copy, or open through a {@code wa.me} link. V1 has no
 * WhatsApp or SMS API, so nothing is sent from the server.
 */
@Entity
@Table(name = "message_templates")
@Getter
@Setter
public class MessageTemplate extends TenantEntity {

    public enum Category {
        GENERAL, WELCOME, FOLLOW_UP, REFILL_REMINDER, ORDER_UPDATE,
        PAYMENT_REMINDER, DELIVERY, APPOINTMENT, FESTIVAL, BIRTHDAY
    }

    public enum Channel { WHATSAPP_MANUAL, SMS_MANUAL, EMAIL_MANUAL, IN_APP }

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 40)
    private Category category = Category.GENERAL;

    @Enumerated(EnumType.STRING)
    @Column(name = "channel", nullable = false, length = 20)
    private Channel channel = Channel.WHATSAPP_MANUAL;

    @Column(name = "subject", length = 200)
    private String subject;

    @Column(name = "body", nullable = false, columnDefinition = "text")
    private String body;

    /** JSON array of placeholder names, e.g. ["patient_name","medicine_name"]. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "variables", columnDefinition = "jsonb")
    private String variables;

    @Column(name = "language", nullable = false, length = 20)
    private String language = "EN";

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Column(name = "usage_count", nullable = false)
    private int usageCount = 0;
}
