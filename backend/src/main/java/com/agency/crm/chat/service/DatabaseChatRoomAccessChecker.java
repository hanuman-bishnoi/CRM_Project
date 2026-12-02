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
                    join roles on roles.id = users.role_id and roles.tenant_id = users.tenant_id
                    where member.tenant_id = :tenantId and member.room_id = :roomId
                      and member.user_id = :userId
                      and member.left_at is null and member.deleted_at is null
                      and room.deleted_at is null
                      and users.status = 'ACTIVE' and users.deleted_at is null
                      and roles.deleted_at is null and (room.team_id is null or room.team_id = users.team_id)
                      and (room.room_type <> 'CONTEXT' or exists (
                          select 1 from lateral (
                              select assigned_to as owner from leads where room.entity_type = 'LEAD'
                                  and tenant_id = :tenantId and id = room.entity_id and deleted_at is null
                              union all select assigned_to from orders where room.entity_type = 'ORDER'
                                  and tenant_id = :tenantId and id = room.entity_id and deleted_at is null
                              union all select assigned_to from tasks where room.entity_type = 'TASK'
                                  and tenant_id = :tenantId and id = room.entity_id and deleted_at is null
                              union all select coalesce(assigned_to, raised_by)
                                  from support_tickets where room.entity_type = 'TICKET'
                                  and tenant_id = :tenantId and id = room.entity_id and deleted_at is null
                          ) business_record
                          left join users owner on owner.tenant_id = :tenantId and owner.id = business_record.owner
                          where (roles.data_scope = 'ALL' or business_record.owner = users.id
                              or (roles.data_scope <> 'OWN' and business_record.owner is null)
                              or (roles.data_scope = 'TEAM' and owner.team_id = users.team_id)
                              or (roles.data_scope = 'BRANCH' and owner.branch_id = users.branch_id))
                            and exists (select 1 from role_permissions rp join permissions p on p.id = rp.permission_id
                                where rp.tenant_id = :tenantId and rp.role_id = roles.id and rp.deleted_at is null
                                  and p.deleted_at is null and p.code = room.entity_type || '_VIEW')
                      ))
                )
                """)
                .param("tenantId", TenantContext.require())
                .param("roomId", roomId)
                .param("userId", userId)
                .query(Boolean.class)
                .single();
    }
}
