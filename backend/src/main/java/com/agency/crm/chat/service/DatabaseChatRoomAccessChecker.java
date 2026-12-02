package com.agency.crm.chat.service;

import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.common.websocket.ChatRoomAccessChecker;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DatabaseChatRoomAccessChecker implements ChatRoomAccessChecker {

    private final JdbcClient jdbc;

    @Override
    public boolean isMember(Long roomId, Long userId) {
        return jdbc.sql("""
                select exists (
                    select 1
                    from chat_room_members member
                    join chat_rooms room on room.id = member.room_id and room.tenant_id = member.tenant_id
                    join users on users.id = member.user_id and users.tenant_id = member.tenant_id
                    where member.tenant_id = :tenantId and member.room_id = :roomId
                      and member.user_id = :userId
                      and member.left_at is null and member.deleted_at is null
                      and room.deleted_at is null
                      and users.status = 'ACTIVE' and users.deleted_at is null
                )
                """)
                .param("tenantId", TenantContext.require())
                .param("roomId", roomId)
                .param("userId", userId)
                .query(Boolean.class)
                .single();
    }
}
