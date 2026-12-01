package com.agency.crm.communication.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/** Manual record of "who was sent what, when" (blueprint module 8). */
@Entity
@Table(name = "message_logs")
@Getter
@Setter
public class MessageLog extends TenantEntity {

    public enum Channel { WHATSAPP_MANUAL, SMS_MANUAL, EMAIL_MANUAL, IN_APP, CALL }

    public enum RecipientType { LEAD, PATIENT, CUSTOMER, EMPLOYEE, OTHER }

    @Column(name = "template_id")
    private Long templateId;

    @Enumerated(EnumType.STRING)
    @Column(name = "channel", nullable = false, length = 20)
    private Channel channel = Channel.WHATSAPP_MANUAL;

    @Enumerated(EnumType.STRING)
    @Column(name = "recipient_type", nullable = false, length = 20)
    private RecipientType recipientType = RecipientType.LEAD;

    @Column(name = "recipient_id")
    private Long recipientId;

    @Column(name = "recipient_name", length = 150)
    private String recipientName;

    @Column(name = "recipient_phone", length = 20)
    private String recipientPhone;

    @Column(name = "recipient_email", length = 150)
    private String recipientEmail;

    @Column(name = "subject", length = 200)
    private String subject;

    @Column(name = "body", nullable = false, columnDefinition = "text")
    private String body;

    @Column(name = "ref_type", length = 30)
    private String refType;

    @Column(name = "ref_id")
    private Long refId;

    @Column(name = "sent_by", nullable = false)
    private Long sentBy;

    @Column(name = "sent_at", nullable = false)
    private Instant sentAt = Instant.now();

    @Column(name = "delivery_note", length = 200)
    private String deliveryNote;
}
