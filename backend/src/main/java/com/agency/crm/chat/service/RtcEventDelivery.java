package com.agency.crm.chat.service;

import com.agency.crm.chat.service.RtcCallService.RtcEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
@Slf4j
public class RtcEventDelivery {
    private final SimpMessagingTemplate messaging;

    @TransactionalEventListener
    public void publish(RtcEvent event) {
        try {
            messaging.convertAndSendToUser(event.recipientId().toString(), "/queue/signal", event);
        } catch (RuntimeException ex) {
            log.warn("Could not push {} for WebRTC call {}", event.type(), event.callId());
        }
    }
}
