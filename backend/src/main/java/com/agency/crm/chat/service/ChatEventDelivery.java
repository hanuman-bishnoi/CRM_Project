package com.agency.crm.chat.service;

import com.agency.crm.chat.service.ChatService.ChatEvent;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.common.websocket.ChatRoomAccessChecker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
@Slf4j
public class ChatEventDelivery {
    private final ChatService chat;
    private final ChatRoomAccessChecker access;
    private final SimpMessagingTemplate messages;

    @TransactionalEventListener
    public void publish(ChatEvent event) {
        try {
            TenantContext.runWith(event.tenantId(), () -> {
                for (Long user : chat.memberIds(event.roomId())) {
                    if (access.isMember(event.roomId(), user)) {
                        messages.convertAndSendToUser(user.toString(), "/queue/chat", event);
                    }
                }
            });
        } catch (RuntimeException ex) {
            log.warn("Chat event {} could not be pushed for room {}", event.type(), event.roomId(), ex);
        }
    }
}
