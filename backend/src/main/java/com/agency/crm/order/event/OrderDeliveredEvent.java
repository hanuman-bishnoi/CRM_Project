package com.agency.crm.order.event;

import java.time.LocalDate;

/**
 * Published when an order moves to DELIVERED. Other modules (refills, loyalty)
 * listen instead of OrderService calling them directly, which keeps module
 * dependencies one-way.
 */
public record OrderDeliveredEvent(Long orderId, Long patientId, LocalDate deliveredOn) {
}
