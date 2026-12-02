package com.agency.crm.chat.service;

import com.agency.crm.common.config.CrmProperties;
import com.agency.crm.common.excel.ExcelService;
import com.agency.crm.common.exception.AccessDeniedDataScopeException;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.security.DataScopeResolver;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.common.websocket.ChatRoomAccessChecker;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.entity.FileUpload;
import com.agency.crm.system.service.AuditService;
import com.agency.crm.system.service.FileService;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.sql.Types;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ChatService {
    private static final String MEMBERS = """
            from chat_room_members m
            join users u on u.tenant_id = m.tenant_id and u.id = m.user_id
            join chat_rooms r on r.tenant_id = m.tenant_id and r.id = m.room_id
            where m.tenant_id = :tenant and m.room_id = :room and m.left_at is null and m.deleted_at is null
              and r.deleted_at is null and u.deleted_at is null and u.status = 'ACTIVE'
              and (r.team_id is null or r.team_id = u.team_id)
            """;
    private static final String ROOMS = """
            select r.id, r.room_type, r.name, r.description, r.team_id, r.entity_type, r.entity_id,
                r.last_message_at, m.unread_count, r.is_archived as archived
            from chat_room_members m join chat_rooms r on r.tenant_id = m.tenant_id and r.id = m.room_id
            where m.tenant_id = :tenant and m.user_id = :user and m.left_at is null and m.deleted_at is null
                and r.deleted_at is null and (r.team_id is null or r.team_id = :team)
            """;
    private static final String MESSAGES = """
            select id, room_id, sender_id, message_type, body, file_id, voice_duration_sec,
                reply_to_id, client_msg_id, created_at, is_edited as edited, edited_at
            from chat_messages where tenant_id = :tenant and room_id = :room and deleted_at is null
            """;

    private final JdbcClient jdbc;
    private final ChatRoomAccessChecker access;
    private final DataScopeResolver scopes;
    private final FileService files;
    private final ApplicationEventPublisher events;
    private final StringRedisTemplate redis;
    private final CrmProperties properties;
    private final ExcelService excel;
    private final AuditService audit;

    public List<Room> rooms(int limit) {
        return roomQuery(ROOMS + " order by r.last_message_at desc nulls last, r.id desc limit :limit")
                .param("limit", limit).query(Room.class).list().stream()
                .filter(room -> !"CONTEXT".equals(room.roomType()) || access.isMember(room.id(), SecurityUtils.requireUserId()))
                .toList();
    }

    @Transactional
    public Room direct(Long otherUserId) {
        long caller = SecurityUtils.requireUserId();
        if (caller == otherUserId) {
            throw new BusinessRuleException("CHAT_SELF", "Choose another staff member");
        }
        requireActiveUser(otherUserId);
        String key = Math.min(caller, otherUserId) + ":" + Math.max(caller, otherUserId);
        Long room = sql("""
                insert into chat_rooms (tenant_id, room_type, direct_key, created_by)
                values (:tenant, 'DIRECT', :key, :user)
                on conflict (tenant_id, direct_key) where direct_key is not null do nothing returning id
                """).param("key", key).param("user", caller).query(Long.class).optional()
                .orElseGet(() -> sql("""
                        select id from chat_rooms where tenant_id = :tenant and direct_key = :key and deleted_at is null
                        """).param("key", key).query(Long.class).single());
        addMember(room, caller, "OWNER");
        addMember(room, otherUserId, "MEMBER");
        return room(room);
    }

    @Transactional
    public Room group(GroupRequest request) {
        long caller = SecurityUtils.requireUserId();
        var selected = new LinkedHashSet<>(request.memberIds());
        selected.remove(caller);
        selected.forEach(this::requireActiveUser);
        long room = sql("""
                insert into chat_rooms (tenant_id, room_type, name, description, created_by)
                values (:tenant, 'GROUP', :name, :description, :user) returning id
                """).param("name", request.name().strip()).param("description", request.description())
                .param("user", caller).query(Long.class).single();
        addMember(room, caller, "OWNER");
        selected.forEach(user -> addMember(room, user, "MEMBER"));
        return room(room);
    }

    @Transactional
    public Room team() {
        var user = SecurityUtils.requireUser();
        Long team = user.getTeamId();
        if (team == null) {
            throw new BusinessRuleException("CHAT_TEAM_REQUIRED", "Your user needs a team assignment");
        }
        String name = sql("select name from teams where tenant_id = :tenant and id = :id and deleted_at is null")
                .param("id", team).query(String.class).optional().orElseThrow(() -> new NotFoundException("Team", team));
        lock("team:" + team);
        long room = sql("""
                select id from chat_rooms where tenant_id = :tenant and team_id = :team
                    and room_type = 'GROUP' and deleted_at is null order by id limit 1
                """).param("team", team).query(Long.class).optional().orElseGet(() -> sql("""
                insert into chat_rooms (tenant_id, room_type, name, team_id, created_by)
                values (:tenant, 'GROUP', :name, :team, :user) returning id
                """).param("team", team).param("name", name).param("user", user.getId()).query(Long.class).single());
        var activeMembers = sql("select id from users where tenant_id = :tenant and team_id = :team"
                + " and status = 'ACTIVE' and deleted_at is null").param("team", team).query(Long.class).list();
        activeMembers.forEach(member -> addMember(room, member, "MEMBER"));
        return room(room);
    }

    @Transactional
    public Room context(ContextType type, Long entityId) {
        String query = switch (type) {
            case LEAD -> "select assigned_to as owner from leads";
            case ORDER -> "select assigned_to as owner from orders";
            case TASK -> "select assigned_to as owner from tasks";
            case TICKET -> "select coalesce(assigned_to, raised_by) as owner from support_tickets";
        };
        var current = SecurityUtils.requireUser();
        if (!current.hasPermission(type.name() + "_VIEW")) {
            throw new AccessDeniedDataScopeException();
        }
        Long owner = sql(query + " where tenant_id = :tenant and id = :id and deleted_at is null")
                .param("id", entityId).query((row, index) -> new Owner(row.getObject("owner", Long.class)))
                .optional().orElseThrow(() -> new NotFoundException(type.name(), entityId)).id();
        scopes.assertCanAccessOwner(owner);
        lock("context:" + type + ":" + entityId);
        Long room = sql("""
                select id from chat_rooms where tenant_id = :tenant and entity_type = :type
                    and entity_id = :entity and room_type = 'CONTEXT' and deleted_at is null
                """).param("type", type.name()).param("entity", entityId).query(Long.class).optional().orElse(null);
        if (room == null) {
            room = sql("""
                    insert into chat_rooms (tenant_id, room_type, entity_type, entity_id, created_by)
                    values (:tenant, 'CONTEXT', :type, :entity, :user) returning id
                    """).param("type", type.name()).param("entity", entityId)
                    .param("user", current.getId()).query(Long.class).single();
        }
        addMember(room, current.getId(), "MEMBER");
        if (owner != null && !Objects.equals(owner, current.getId())) {
            addMember(room, owner, "MEMBER");
        }
        return room(room);
    }

    public List<Member> members(Long roomId) {
        requireMembership(roomId);
        return sql("select u.id, u.name, m.member_role, m.last_read_message_id " + MEMBERS + " order by u.id")
                .param("room", roomId).query(Member.class).list();
    }

    @Transactional
    public void changeMember(Long roomId, Long userId, boolean add) {
        Room room = room(roomId);
        long caller = SecurityUtils.requireUserId();
        boolean isOwner = sql("select exists(select 1 " + MEMBERS + " and u.id = :user and m.member_role = 'OWNER')")
                .param("room", roomId).param("user", caller).query(Boolean.class).single();
        if (!isOwner || !room.roomType().equals("GROUP") || room.teamId() != null || caller == userId) {
            throw new AccessDeniedDataScopeException();
        }
        lock("room:" + roomId);
        if (add) {
            requireActiveUser(userId);
            addMember(roomId, userId, "MEMBER");
        } else {
            sql("""
                    update chat_room_members set left_at = now(), unread_count = 0
                    where tenant_id = :tenant and room_id = :room and user_id = :user and left_at is null
                    """).param("room", roomId).param("user", userId).update();
        }
    }

    @Transactional
    public List<Message> messages(Long room, Long before, String search, int limit) {
        requireMembership(room);
        if ("CONTEXT".equals(room(room).roomType())) {
            audit.recordSensitive("ChatRoom", room, AuditLog.Action.VIEW_SENSITIVE, "Read context conversation");
        }
        return sql(MESSAGES + """
                and (:before is null or id < :before)
                and (:search is null or position(lower(:search) in lower(body)) > 0)
                order by id desc limit :limit
                """).param("room", room).param("before", before, Types.BIGINT).param("search", search, Types.VARCHAR)
                .param("limit", limit).query(Message.class).list();
    }

    @Transactional
    public Message send(Long room, MessageRequest request) {
        lock("room:" + room);
        requireMembership(room);
        if (room(room).archived()) {
            throw new BusinessRuleException("CHAT_ARCHIVED", "This room is archived");
        }
        Long user = SecurityUtils.requireUserId();
        String body = request.body() == null || request.body().isBlank() ? null : request.body();
        MessageType type = request.type() == null ? MessageType.TEXT : request.type();
        if (type == MessageType.TEXT && (body == null || request.fileId() != null)
                || type != MessageType.TEXT && request.fileId() == null) {
            throw new BusinessRuleException("CHAT_MESSAGE_CONTENT", "Provide content matching the message type");
        }
        if (request.replyToId() != null) {
            message(room, request.replyToId());
        }
        if (request.fileId() != null) {
            var file = files.getMetadata(request.fileId());
            if (file.getCategory() != FileUpload.Category.CHAT || !user.equals(file.getUploadedBy())
                    || !"CHAT_ROOM".equals(file.getRefType()) || !room.equals(file.getRefId())) {
                throw new AccessDeniedDataScopeException();
            }
            if (type == MessageType.IMAGE && !file.getMimeType().startsWith("image/")
                    || type == MessageType.VOICE_NOTE && !file.getMimeType().startsWith("audio/")
                       && !file.getMimeType().equals("video/webm")) {
                throw new BusinessRuleException("CHAT_ATTACHMENT_TYPE", "Attachment format does not match the message type");
            }
        }

        var mentions = request.mentionUserIds() == null ? List.<Long>of() : request.mentionUserIds().stream().distinct().toList();
        for (Long mention : mentions) {
            if (!access.isMember(room, mention)) {
                throw new BusinessRuleException("CHAT_MENTION_INVALID", "Mentioned users must be in the room");
            }
        }
        var inserted = sql("""
                insert into chat_messages (tenant_id, room_id, sender_id, message_type, body, file_id,
                    voice_duration_sec, reply_to_id, mentions, client_msg_id, created_by)
                values (:tenant, :room, :sender, :type, :body, :file, :duration, :reply, cast(:mentions as jsonb),
                    :clientId, :sender)
                on conflict (room_id, sender_id, client_msg_id) where client_msg_id is not null do nothing returning id
                """).param("room", room).param("sender", user).param("type", type.name()).param("body", body)
                .param("file", request.fileId(), Types.BIGINT).param("duration", request.voiceDurationSec(), Types.INTEGER)
                .param("reply", request.replyToId(), Types.BIGINT).param("mentions", mentions.toString())
                .param("clientId", request.clientMsgId()).query(Long.class).optional();
        if (inserted.isEmpty()) {
            return sql(MESSAGES + " and sender_id = :sender and client_msg_id = :client")
                    .param("room", room).param("sender", user).param("client", request.clientMsgId())
                    .query(Message.class).optional().orElseThrow(() -> new BusinessRuleException(
                            "CHAT_CLIENT_ID_REUSED", "The message ID is already in use"));
        }
        String preview = body == null ? type.name() : body.substring(0, body.offsetByCodePoints(0,
                Math.min(200, body.codePointCount(0, body.length()))));
        sql("""
                update chat_rooms set last_message_at = now(), last_message_preview = :preview, message_count = message_count + 1
                where tenant_id = :tenant and id = :room
                """).param("room", room).param("preview", preview).update();
        sql("""
                update chat_room_members set unread_count = unread_count + 1
                where tenant_id = :tenant and room_id = :room and user_id <> :sender and deleted_at is null and left_at is null
                """).param("room", room).param("sender", user).update();
        Message message = message(room, inserted.get());
        event(room, "MESSAGE", message, mentions);
        return message;
    }

    @Transactional
    public Message edit(Long room, Long id, String body) {
        lock("room:" + room);
        requireMembership(room);
        Message old = message(room, id);
        if (!old.senderId().equals(SecurityUtils.requireUserId()) || !"TEXT".equals(old.messageType())) {
            throw new AccessDeniedDataScopeException();
        }
        sql("""
                update chat_messages set body = :body, is_edited = true, edited_at = now(), updated_at = now()
                where tenant_id = :tenant and room_id = :room and id = :id
                """).param("room", room).param("id", id).param("body", body).update();
        Message updated = message(room, id);
        event(room, "EDIT", updated, List.of());
        return updated;
    }

    @Transactional
    public void delete(Long room, Long id) {
        if (!SecurityUtils.isAdmin()) {
            throw new AccessDeniedDataScopeException();
        }
        lock("room:" + room);
        requireMembership(room);
        message(room, id);
        sql("""
                update chat_messages set deleted_at = now()
                where tenant_id = :tenant and room_id = :room and id = :id
                """).param("room", room).param("id", id).update();
        for (Long member : memberIds(room)) {
            updateUnread(room, member);
        }
        audit.recordSensitive("ChatRoom", room, AuditLog.Action.DELETE, "Deleted conversation message " + id);
        event(room, "DELETE", id, List.of());
    }

    @Transactional
    public void read(Long room, Long id) {
        lock("room:" + room);
        requireMembership(room);
        message(room, id);
        Long user = SecurityUtils.requireUserId();
        sql("""
                insert into chat_message_reads(tenant_id, message_id, room_id, user_id)
                values (:tenant, :id, :room, :user) on conflict (message_id, user_id) do nothing
                """).param("room", room).param("id", id).param("user", user).update();
        int changed = sql("""
                update chat_room_members set last_read_message_id = :id, last_read_at = now()
                where tenant_id = :tenant and room_id = :room and user_id = :user and coalesce(last_read_message_id, 0) < :id
                """).param("room", room).param("id", id).param("user", user).update();
        if (changed > 0) {
            updateUnread(room, user);
            event(room, "READ", new Read(user, id), List.of());
        }
    }

    public Upload upload(Long room, MultipartFile file) {
        requireMembership(room);
        var uploaded = files.upload(file, FileUpload.Category.CHAT, "CHAT_ROOM", room);
        return new Upload(uploaded.getId(), uploaded.getOriginalName(), uploaded.getMimeType(), uploaded.getSizeBytes());
    }

    public FileService.FileContent download(Long room, Long messageId) {
        requireMembership(room);
        Long fileId = message(room, messageId).fileId();
        if (fileId == null) {
            throw new NotFoundException("Chat attachment", messageId);
        }
        return files.download(fileId);
    }

    public void heartbeat() {
        redis.opsForValue().set(presenceKey(SecurityUtils.requireUserId()), "1", Duration.ofSeconds(60));
    }

    public List<Long> online(Long room) {
        requireMembership(room);
        return memberIds(room).stream().filter(user -> Boolean.TRUE.equals(redis.hasKey(presenceKey(user)))).toList();
    }

    @Transactional
    public void typing(Long room) {
        requireMembership(room);
        event(room, "TYPING", SecurityUtils.requireUserId(), List.of());
    }

    @Transactional
    public int expire() {
        return sql("""
                update chat_messages m set deleted_at = coalesce(m.deleted_at, now()), body = '', file_id = null, mentions = null
                from chat_rooms r where r.tenant_id = :tenant and m.tenant_id = :tenant and m.room_id = r.id
                    and (m.body is distinct from '' or m.file_id is not null)
                    and m.created_at < now() - make_interval(days => coalesce(r.retention_days, :days))
                """).param("days", properties.getRetention().getChatDays()).update();
    }

    public byte[] export(Long room) {
        if (!SecurityUtils.isAdmin()) {
            throw new AccessDeniedDataScopeException();
        }
        boolean exists = sql("""
                select exists(select 1 from chat_rooms where tenant_id = :tenant and id = :room and deleted_at is null)
                """).param("room", room).query(Boolean.class).single();
        if (!exists) {
            throw new NotFoundException("Chat room", room);
        }
        List<Message> messages = sql(MESSAGES + " order by id limit 10001")
                .param("room", room).query(Message.class).list();
        if (messages.size() > 10_000) {
            throw new BusinessRuleException("CHAT_EXPORT_LIMIT", "This room exceeds the single-file export limit");
        }
        List<ExcelService.Column<Message>> columns = List.of(
                new ExcelService.Column<>("Message ID", Message::id),
                new ExcelService.Column<>("Sender ID", Message::senderId),
                new ExcelService.Column<>("Type", Message::messageType),
                new ExcelService.Column<>("Message", Message::body),
                new ExcelService.Column<>("Attachment ID", Message::fileId),
                new ExcelService.Column<>("Reply to", Message::replyToId),
                new ExcelService.Column<>("Sent at", Message::createdAt),
                new ExcelService.Column<>("Edited at", Message::editedAt));
        byte[] content = excel.write("Room messages", columns, messages);
        audit.recordSensitive("ChatRoom", room, AuditLog.Action.EXPORT, "Exported room message history");
        return content;
    }

    public void requireMembership(Long room) {
        if (!access.isMember(room, SecurityUtils.requireUserId())) {
            throw new AccessDeniedDataScopeException();
        }
    }

    public List<Long> memberIds(Long room) {
        return sql("select u.id " + MEMBERS).param("room", room).query(Long.class).list();
    }

    private void event(Long room, String type, Object payload, List<Long> mentions) {
        events.publishEvent(new ChatEvent(TenantContext.require(), room, type, payload, mentions));
    }

    private void updateUnread(Long room, Long user) {
        sql("""
                update chat_room_members m set unread_count = (select count(*) from chat_messages message
                    where message.tenant_id = :tenant and message.room_id = :room and message.deleted_at is null
                        and message.sender_id <> :user and message.id > coalesce(m.last_read_message_id, 0))
                where m.tenant_id = :tenant and m.room_id = :room and m.user_id = :user
                """).param("room", room).param("user", user).update();
    }

    private Room room(Long id) {
        return roomQuery(ROOMS + " and r.id = :id").param("id", id).query(Room.class).optional()
                .orElseThrow(AccessDeniedDataScopeException::new);
    }

    private JdbcClient.StatementSpec roomQuery(String query) {
        var caller = SecurityUtils.requireUser();
        return sql(query).param("user", caller.getId()).param("team", caller.getTeamId(), Types.BIGINT);
    }

    private Message message(Long room, Long id) {
        return sql(MESSAGES + " and id = :id").param("room", room).param("id", id)
                .query(Message.class).optional().orElseThrow(() -> new NotFoundException("Chat message", id));
    }

    private void addMember(Long room, Long user, String role) {
        sql("""
                insert into chat_room_members (tenant_id, room_id, user_id, member_role, created_by)
                values (:tenant, :room, :user, :role, :by)
                on conflict (room_id, user_id) do update set left_at = null, deleted_at = null, joined_at = now()
                where chat_room_members.left_at is not null or chat_room_members.deleted_at is not null
                """).param("room", room).param("user", user).param("role", role)
                .param("by", SecurityUtils.requireUserId()).update();
    }

    private void requireActiveUser(Long user) {
        boolean active = sql("select exists(select 1 from users where tenant_id = :tenant and id = :user"
                + " and status = 'ACTIVE' and deleted_at is null)").param("user", user).query(Boolean.class).single();
        if (!active) {
            throw new NotFoundException("Active user", user);
        }
    }

    private void lock(String key) {
        jdbc.sql("select pg_advisory_xact_lock(hashtextextended(:key, 0))")
                .param("key", "crm:chat:" + TenantContext.require() + ":" + key).query((row, index) -> true).single();
    }

    private JdbcClient.StatementSpec sql(String query) {
        return jdbc.sql(query).param("tenant", TenantContext.require());
    }

    private String presenceKey(Long user) {
        return "crm:presence:" + TenantContext.require() + ":" + user;
    }

    public enum ContextType { LEAD, ORDER, TASK, TICKET }
    public enum MessageType { TEXT, FILE, IMAGE, VOICE_NOTE }
    public record GroupRequest(@NotBlank @Size(max = 150) String name, @Size(max = 300) String description,
                               @NotEmpty @Size(max = 99) List<@NotNull @Positive Long> memberIds) {}
    public record MessageRequest(MessageType type, @Size(max = 10000) String body, @Positive Long fileId,
                                 @Min(1) @Max(3600) Integer voiceDurationSec, @Positive Long replyToId,
                                 @Size(max = 64) String clientMsgId,
                                 @Size(max = 50) List<@NotNull @Positive Long> mentionUserIds) {}
    public record Room(Long id, String roomType, String name, String description, Long teamId, String entityType,
                       Long entityId, OffsetDateTime lastMessageAt, int unreadCount, boolean archived) {}
    public record Member(Long id, String name, String memberRole, Long lastReadMessageId) {}
    public record Message(Long id, Long roomId, Long senderId, String messageType, String body, Long fileId,
                          Integer voiceDurationSec, Long replyToId, String clientMsgId, OffsetDateTime createdAt,
                          boolean edited, OffsetDateTime editedAt) {}
    public record Upload(Long id, String filename, String contentType, long sizeBytes) {}
    public record Read(Long userId, Long messageId) {}
    private record Owner(Long id) {}
    public record ChatEvent(long tenantId, Long roomId, String type, Object data, List<Long> mentions) {}
}
