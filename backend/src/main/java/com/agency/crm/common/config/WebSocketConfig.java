package com.agency.crm.common.config;

import com.agency.crm.common.websocket.WebSocketAuthChannelInterceptor;
import com.agency.crm.common.websocket.WebSocketExpirationHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;

/**
 * STOMP over WebSocket for chat, notifications and WebRTC signalling
 * (blueprint module 19).
 *
 * <p>Destinations:
 * <ul>
 *   <li>{@code /topic/rooms/{id}} - chat room broadcast</li>
 *   <li>{@code /user/queue/notifications} - in-app notifications</li>
 *   <li>{@code /user/queue/signal} - WebRTC offer / answer / ICE</li>
 * </ul>
 *
 * <p>A simple in-memory broker is enough for one VPS. Redis pub/sub
 * ({@code crm:chat:broadcast}) carries messages between instances when the
 * deployment grows past one node.
 */
@Configuration
@EnableWebSocketMessageBroker
@RequiredArgsConstructor
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private final WebSocketAuthChannelInterceptor authChannelInterceptor;
    private final CrmProperties properties;

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws")
                .setAllowedOriginPatterns(
                        properties.getSecurity().getCors().getAllowedOrigins().toArray(String[]::new))
                .withSockJS()
                .setHeartbeatTime(25_000);
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic", "/queue")
                .setHeartbeatValue(new long[]{10_000, 10_000})
                .setTaskScheduler(webSocketHeartbeatScheduler());
        registry.setApplicationDestinationPrefixes("/app");
        registry.setUserDestinationPrefix("/user");
    }

    @Bean
    public TaskScheduler webSocketHeartbeatScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("ws-heartbeat-");
        scheduler.setRemoveOnCancelPolicy(true);
        return scheduler;
    }

    @Override
    public void configureWebSocketTransport(WebSocketTransportRegistration registration) {
        registration.addDecoratorFactory(handler -> new WebSocketExpirationHandler(
                handler, webSocketHeartbeatScheduler()));
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        // Authenticates CONNECT and authorises every SUBSCRIBE / SEND frame.
        registration.interceptors(authChannelInterceptor);
    }
}
