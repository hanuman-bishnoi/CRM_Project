package com.agency.crm.common.websocket;

import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ScheduledFuture;

@Slf4j
public class WebSocketExpirationHandler extends WebSocketHandlerDecorator {

    static final String EXPIRES_AT = WebSocketExpirationHandler.class.getName() + ".expiresAt";
    private static final String CLOSE_TASK = WebSocketExpirationHandler.class.getName() + ".closeTask";

    private final TaskScheduler scheduler;

    public WebSocketExpirationHandler(WebSocketHandler delegate, TaskScheduler scheduler) {
        super(delegate);
        this.scheduler = scheduler;
    }

    @Override
    public void handleMessage(WebSocketSession session, WebSocketMessage<?> message) throws Exception {
        super.handleMessage(session, message);
        Map<String, Object> attributes = session.getAttributes();
        if (session.isOpen() && attributes.get(EXPIRES_AT) instanceof Instant expiration) {
            attributes.computeIfAbsent(CLOSE_TASK, key -> scheduler.schedule(() -> closeExpired(session), expiration));
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus closeStatus) throws Exception {
        if (session.getAttributes().remove(CLOSE_TASK) instanceof ScheduledFuture<?> task) {
            task.cancel(false);
        }
        super.afterConnectionClosed(session, closeStatus);
    }

    private void closeExpired(WebSocketSession session) {
        try {
            if (session.isOpen()) {
                session.close(CloseStatus.POLICY_VIOLATION.withReason("Access token expired"));
            }
        } catch (IOException ex) {
            log.warn("Could not close expired WebSocket session {}", session.getId(), ex);
        }
    }
}
