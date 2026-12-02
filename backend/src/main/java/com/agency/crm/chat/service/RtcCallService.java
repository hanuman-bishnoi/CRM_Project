package com.agency.crm.chat.service;

import com.agency.crm.common.config.CrmProperties;
import com.agency.crm.common.exception.AccessDeniedDataScopeException;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.common.websocket.ChatRoomAccessChecker;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RtcCallService {
    private static final String SELECT = """
            select c.id, c.room_id, c.caller_id, callee.user_id as callee_id, c.call_type, c.status,
                   c.started_at, c.answered_at, c.ended_at, c.duration_sec, c.end_reason
            from rtc_calls c join rtc_call_participants callee on callee.tenant_id = c.tenant_id
                and callee.call_id = c.id and callee.role = 'CALLEE'
            where c.tenant_id = :tenant and c.purpose = 'INTERNAL' and c.deleted_at is null
            """;
    private final JdbcClient jdbc;
    private final ChatRoomAccessChecker access;
    private final ApplicationEventPublisher events;
    private final CrmProperties properties;

    @Transactional
    public Call start(StartRequest request) {
        long caller = SecurityUtils.requireUserId();
        long callee = request.calleeId();
        if (caller == callee) {
            throw new BusinessRuleException("RTC_SELF", "Choose another participant");
        }
        requireMembers(request.roomId(), caller, callee);
        lockUser(Math.min(caller, callee));
        lockUser(Math.max(caller, callee));
        if (sql("""
                select exists(select 1 from rtc_call_participants p join rtc_calls c
                  on c.tenant_id = p.tenant_id and c.id = p.call_id
                  where c.tenant_id = :tenant and c.deleted_at is null and p.deleted_at is null
                    and p.user_id in (:caller, :callee) and c.status in ('RINGING','ANSWERED'))
                """).param("caller", caller).param("callee", callee).query(Boolean.class).single()) {
            throw new BusinessRuleException("RTC_BUSY", "A participant is already in a call");
        }
        long callId = sql("""
                insert into rtc_calls (tenant_id, room_id, caller_id, call_type, created_by)
                values (:tenant, :room, :caller, :type, :caller) returning id
                """).param("room", request.roomId()).param("caller", caller)
                .param("type", request.callType().name()).query(Long.class).single();
        sql("""
                insert into rtc_call_participants (tenant_id, call_id, user_id, role, joined_at, answer_status, created_by)
                values (:tenant, :call, :caller, 'CALLER', now(), 'JOINED', :caller),
                       (:tenant, :call, :callee, 'CALLEE', null, 'RINGING', :caller)
                """).param("call", callId).param("caller", caller).param("callee", callee).update();
        Call started = require(callId, false);
        event(callee, callId, "INCOMING", started);
        return started;
    }

    public Call get(Long id) {
        Call call = require(id, false);
        requireParticipant(call);
        return call;
    }

    public List<Call> history(int limit) {
        return sql(SELECT + " and (c.caller_id = :user or callee.user_id = :user) order by c.started_at desc limit :limit")
                .param("user", SecurityUtils.requireUserId()).param("limit", limit).query(Call.class).list();
    }

    @Transactional
    public Call act(Long id, Action action) {
        Call call = require(id, true);
        long user = requireParticipant(call);
        boolean isCallee = call.calleeId().equals(user);
        if (action == Action.ACCEPT || action == Action.REJECT) {
            if (!isCallee || !"RINGING".equals(call.status())) {
                throw new BusinessRuleException("RTC_ACTION", "Only the callee can respond to a ringing call");
            }
            requireMembers(call.roomId(), call.callerId(), call.calleeId());
        }
        if (action == Action.ACCEPT) {
            sql("update rtc_calls set status = 'ANSWERED', answered_at = now(), updated_at = now()"
                    + " where tenant_id = :tenant and id = :id").param("id", id).update();
            sql("update rtc_call_participants set joined_at = now(), answer_status = 'JOINED'"
                    + " where tenant_id = :tenant and call_id = :id and role = 'CALLEE'").param("id", id).update();
        } else if (action == Action.REJECT) {
            finish(id, "REJECTED", "DECLINED");
        } else if ("ANSWERED".equals(call.status()) || "RINGING".equals(call.status())) {
            finish(id, "ENDED", "HANGUP");
        } else {
            return call;
        }
        Call updated = require(id, false);
        event(isCallee ? call.callerId() : call.calleeId(), id, "STATUS", updated);
        return updated;
    }

    @Transactional
    public void signal(Long id, SignalRequest request) {
        Call call = require(id, false);
        long user = requireParticipant(call);
        if (!"ANSWERED".equals(call.status())) {
            throw new BusinessRuleException("RTC_NOT_ANSWERED", "The callee must accept before exchanging WebRTC signals");
        }
        requireMembers(call.roomId(), call.callerId(), call.calleeId());
        if (!request.data().isObject() || request.data().toString().length() > 65_536) {
            throw new BusinessRuleException("RTC_SIGNAL_PAYLOAD", "Send a WebRTC JSON object within the size limit");
        }
        event(call.callerId().equals(user) ? call.calleeId() : call.callerId(), id, request.kind().name(), request.data());
    }

    @Transactional
    public int markMissed() {
        List<Call> missed = sql(SELECT + " and c.status = 'RINGING' and c.started_at < now() - interval '45 seconds'"
                + " order by c.id limit 1000 for update of c skip locked").query(Call.class).list();
        for (Call call : missed) {
            finish(call.id(), "MISSED", "NO_ANSWER");
            Call changed = require(call.id(), false);
            event(call.callerId(), call.id(), "STATUS", changed);
            event(call.calleeId(), call.id(), "STATUS", changed);
        }
        return missed.size();
    }

    public IceConfiguration ice() {
        return iceFor(TenantContext.require(), SecurityUtils.requireUserId().toString());
    }

    public IceConfiguration iceFor(long tenantId, String participant) {
        var rtc = properties.getRtc();
        List<IceServer> servers = new ArrayList<>();
        if (!rtc.getStunUrls().isEmpty()) {
            servers.add(new IceServer(rtc.getStunUrls(), null, null));
        }
        Instant expires = null;
        if (!rtc.getTurnUrls().isEmpty() && !rtc.getTurnStaticSecret().isBlank()) {
            long lifetime = Math.max(60, Math.min(3600, rtc.getCredentialTtlSeconds()));
            expires = Instant.now().plusSeconds(lifetime);
            String username = expires.getEpochSecond() + ":" + tenantId + "-" + participant;
            servers.add(new IceServer(rtc.getTurnUrls(), username, sign(username, rtc.getTurnStaticSecret())));
        }
        return new IceConfiguration(servers, expires);
    }

    private String sign(String username, String secret) {
        try {
            Mac hmac = Mac.getInstance("HmacSHA1");
            hmac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
            return Base64.getEncoder().encodeToString(hmac.doFinal(username.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Could not issue TURN credentials", ex);
        }
    }

    private void finish(Long id, String status, String reason) {
        sql("""
                update rtc_calls set status = :status, end_reason = :reason, ended_at = now(), updated_at = now(),
                    duration_sec = greatest(0, coalesce(extract(epoch from now() - answered_at)::int, 0))
                where tenant_id = :tenant and id = :id
                """).param("status", status).param("reason", reason).param("id", id).update();
        sql("""
                update rtc_call_participants set left_at = now(), updated_at = now(),
                    duration_sec = greatest(0, coalesce(extract(epoch from now() - joined_at)::int, 0)),
                    answer_status = case when answer_status = 'JOINED' then 'LEFT'
                        when :status in ('REJECTED','MISSED') then :status else 'LEFT' end
                where tenant_id = :tenant and call_id = :id
                """).param("status", status).param("id", id).update();
    }

    private Call require(Long id, boolean lock) {
        return sql(SELECT + " and c.id = :id" + (lock ? " for update of c" : ""))
                .param("id", id).query(Call.class).optional().orElseThrow(() -> new NotFoundException("Call", id));
    }

    private long requireParticipant(Call call) {
        long user = SecurityUtils.requireUserId();
        if (!call.callerId().equals(user) && !call.calleeId().equals(user)) {
            throw new AccessDeniedDataScopeException();
        }
        return user;
    }

    private void requireMembers(Long room, Long caller, Long callee) {
        if (!access.isMember(room, caller) || !access.isMember(room, callee)) {
            throw new AccessDeniedDataScopeException();
        }
    }

    private void lockUser(long user) {
        jdbc.sql("select pg_advisory_xact_lock(hashtextextended(:key, 0))")
                .param("key", "crm:rtc:" + TenantContext.require() + ":" + user).query((row, index) -> true).single();
    }

    private void event(Long user, Long call, String type, Object payload) {
        events.publishEvent(new RtcEvent(user, call, type, payload));
    }

    private JdbcClient.StatementSpec sql(String statement) {
        return jdbc.sql(statement).param("tenant", TenantContext.require());
    }

    public enum CallType { VOICE, VIDEO }
    public enum Action { ACCEPT, REJECT, END }
    public enum SignalKind { OFFER, ANSWER, ICE }
    public record StartRequest(@NotNull @Positive Long roomId, @NotNull @Positive Long calleeId, @NotNull CallType callType) {}
    public record SignalRequest(@NotNull SignalKind kind, @NotNull JsonNode data) {}
    public record Call(Long id, Long roomId, Long callerId, Long calleeId, String callType, String status,
                       OffsetDateTime startedAt, OffsetDateTime answeredAt, OffsetDateTime endedAt,
                       int durationSec, String endReason) {}
    public record IceServer(List<String> urls, String username, String credential) {}
    public record IceConfiguration(List<IceServer> iceServers, Instant expiresAt) {}
    public record RtcEvent(Long recipientId, Long callId, String type, Object data) {}
}
