package com.agency.crm.common.websocket;

/**
 * Narrow seam so the WebSocket interceptor can ask "is this user in this room?"
 * without the common layer depending on the chat module's internals.
 */
public interface ChatRoomAccessChecker {

    boolean isMember(Long roomId, Long userId);
}
