package com.agency.crm.common.websocket;

import com.agency.crm.common.security.DataScope;
import com.agency.crm.common.security.JwtService;
import com.agency.crm.common.security.PermissionCache;
import com.agency.crm.common.security.TokenStore;
import com.agency.crm.common.security.UserPrincipal;
import com.agency.crm.common.tenant.TenantContext;
import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.Set;
import java.time.Instant;

/**
 * WebSocket security (blueprint 7.9): the JWT is checked on CONNECT, the
 * connection is refused without a valid token, and room membership is verified
 * on every SUBSCRIBE and SEND so a user cannot listen to another room.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class WebSocketAuthChannelInterceptor implements ChannelInterceptor {

    private static final String ROOM_TOPIC_PREFIX = "/topic/rooms/";

    private final JwtService jwtService;
    private final TokenStore tokenStore;
    private final PermissionCache permissionCache;
    private final ChatRoomAccessChecker roomAccessChecker;

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() == null) {
            return message;
        }

        switch (accessor.getCommand()) {
            case CONNECT, STOMP -> authenticate(accessor);
            case SUBSCRIBE -> authoriseDestination(accessor, accessor.getDestination());
            case SEND -> throw new IllegalArgumentException("Client messages use the authenticated HTTP API");
            default -> { /* DISCONNECT, ACK and heartbeats need no checks */ }
        }
        return message;
    }

    private void authenticate(StompHeaderAccessor accessor) {
        String token = firstHeader(accessor, "Authorization");
        if (token != null && token.startsWith("Bearer ")) {
            token = token.substring(7).trim();
        } else {
            token = firstHeader(accessor, "token");
        }
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("WebSocket connection requires an access token");
        }

        Optional<Claims> parsed = jwtService.parse(token, JwtService.TYPE_ACCESS);
        if (parsed.isEmpty()) {
            throw new IllegalArgumentException("WebSocket token is invalid or expired");
        }
        Claims claims = parsed.get();
        if (tokenStore.isAccessTokenBlacklisted(claims.getId())) {
            throw new IllegalArgumentException("WebSocket token has been revoked");
        }
        if (Boolean.TRUE.equals(claims.get(JwtService.CLAIM_MUST_CHANGE_PASSWORD, Boolean.class))) {
            throw new IllegalArgumentException("Change the initial password before connecting");
        }

        Long roleId = numeric(claims.get(JwtService.CLAIM_ROLE_ID));
        Set<String> permissions = roleId == null ? Set.of() : permissionCache.getPermissions(roleId);
        String scope = claims.get(JwtService.CLAIM_SCOPE, String.class);

        UserPrincipal principal = UserPrincipal.builder()
                .id(Long.parseLong(claims.getSubject()))
                .tenantId(numeric(claims.get(JwtService.CLAIM_TENANT)))
                .name(claims.get(JwtService.CLAIM_NAME, String.class))
                .email(claims.get(JwtService.CLAIM_EMAIL, String.class))
                .roleId(roleId)
                .roleCode(claims.get(JwtService.CLAIM_ROLE, String.class))
                .dataScope(scope == null ? DataScope.OWN : DataScope.valueOf(scope))
                .teamId(numeric(claims.get(JwtService.CLAIM_TEAM)))
                .branchId(numeric(claims.get(JwtService.CLAIM_BRANCH)))
                .permissions(permissions)
                .tokenId(claims.getId())
                .build();

        accessor.setUser(new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()) {
            @Override
            public String getName() {
                return principal.getId().toString();
            }
        });
        accessor.getSessionAttributes().put("tenantId", principal.getTenantId());
        accessor.getSessionAttributes().put("userId", principal.getId());
        accessor.getSessionAttributes().put(WebSocketExpirationHandler.EXPIRES_AT, claims.getExpiration().toInstant());
        log.debug("WebSocket connected: user {} tenant {}", principal.getId(), principal.getTenantId());
    }

    private void authoriseDestination(StompHeaderAccessor accessor, String destination) {
        UserPrincipal principal = principalOf(accessor);
        Object expiresAt = accessor.getSessionAttributes() == null ? null
                : accessor.getSessionAttributes().get(WebSocketExpirationHandler.EXPIRES_AT);
        if (principal == null || !(expiresAt instanceof Instant expiry) || !expiry.isAfter(Instant.now())
                || tokenStore.isAccessTokenBlacklisted(principal.getTokenId())) {
            throw new IllegalArgumentException("Not authenticated on this WebSocket session");
        }
        if (destination == null) {
            throw new IllegalArgumentException("A subscription destination is required");
        }
        if (destination.startsWith(ROOM_TOPIC_PREFIX) && principal.hasPermission("CHAT_VIEW")) {
            Long roomId = parseRoomId(destination.substring(ROOM_TOPIC_PREFIX.length()));
            if (roomId == null) {
                throw new IllegalArgumentException("Malformed room destination: " + destination);
            }
            TenantContext.runWith(principal.getTenantId(), () -> {
                if (!roomAccessChecker.isMember(roomId, principal.getId())) {
                    throw new IllegalArgumentException("Not a member of room " + roomId);
                }
            });
            return;
        }
        boolean allowed = switch (destination) {
            case "/user/queue/notifications" -> principal.hasPermission("NOTIFICATION_VIEW");
            case "/user/queue/chat" -> principal.hasPermission("CHAT_VIEW");
            case "/user/queue/signal" -> principal.hasPermission("RTC_CALL_HISTORY")
                    || principal.hasPermission("RTC_CALL_START");
            default -> false;
        };
        if (!allowed) {
            throw new IllegalArgumentException("This subscription is unavailable");
        }
    }

    private Long parseRoomId(String raw) {
        String head = raw.split("/", -1)[0];
        try {
            return Long.parseLong(head);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private UserPrincipal principalOf(StompHeaderAccessor accessor) {
        if (accessor.getUser() instanceof UsernamePasswordAuthenticationToken token
                && token.getPrincipal() instanceof UserPrincipal principal) {
            return principal;
        }
        return null;
    }

    private String firstHeader(StompHeaderAccessor accessor, String name) {
        var values = accessor.getNativeHeader(name);
        return values == null || values.isEmpty() ? null : values.get(0);
    }

    private Long numeric(Object value) {
        return value instanceof Number number ? number.longValue() : null;
    }
}
