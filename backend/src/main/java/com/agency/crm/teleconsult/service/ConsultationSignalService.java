package com.agency.crm.teleconsult.service;

import com.agency.crm.chat.service.RtcCallService;
import com.agency.crm.common.crypto.CryptoService;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.tenant.TenantContext;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ConsultationSignalService {
    private static final int MAX_SIGNAL_PAYLOAD = 65_536;
    private final JdbcClient jdbc;
    private final CryptoService crypto;
    private final ObjectMapper json;
    private final RtcCallService rtc;

    @Transactional
    public void doctorSend(Long appointment, Input input) {
        send(asDoctor(appointment), Target.GUEST, input);
    }

    @Transactional
    public List<Signal> doctorPoll(Long appointment) {
        return poll(asDoctor(appointment), Target.DOCTOR);
    }

    @Transactional
    public void guestSend(String token, Input input) {
        send(asGuest(token), Target.DOCTOR, input);
    }

    @Transactional
    public List<Signal> guestPoll(String token) {
        return poll(asGuest(token), Target.GUEST);
    }

    @Transactional(readOnly = true)
    public RtcCallService.IceConfiguration guestIce(String token) {
        Channel channel = asGuest(token);
        return rtc.iceFor(channel.tenantId(), "guest-" + channel.appointmentId());
    }

    @Transactional
    public int cleanup() {
        long tenant = TenantContext.require();
        int removed = jdbc.sql("""
                delete from consultation_signals where tenant_id = :tenant and created_at < now() - interval '10 minutes'
                """).param("tenant", tenant).update();
        return removed + jdbc.sql("delete from consultation_guest_sessions where tenant_id = :tenant and expires_at <= now()")
                .param("tenant", tenant).update();
    }

    private Channel asDoctor(Long appointmentId) {
        return jdbc.sql("""
                select a.tenant_id, a.id as appointment_id from appointments a
                join doctors d on d.tenant_id = a.tenant_id and d.id = a.doctor_id
                where a.tenant_id = :tenant and a.id = :appointment and a.status = 'IN_PROGRESS'
                    and a.consult_mode in ('AUDIO','VIDEO') and a.deleted_at is null
                    and d.user_id = :doctor and d.is_active and d.is_verified and d.deleted_at is null
                """).param("tenant", TenantContext.require()).param("appointment", appointmentId)
                .param("doctor", SecurityUtils.requireUserId()).query(Channel.class).optional()
                .orElseThrow(() -> new NotFoundException("Active consultation channel", appointmentId));
    }

    private Channel asGuest(String token) {
        if (token == null || !token.startsWith("Bearer ") || !token.substring(7).matches("[a-zA-Z0-9_-]{43}")) {
            throw new NotFoundException("Consultation session is unavailable");
        }
        return jdbc.sql("""
                select s.tenant_id, s.appointment_id from consultation_guest_sessions s
                join appointments a on a.tenant_id = s.tenant_id and a.id = s.appointment_id
                where s.token_hash = :hash and s.expires_at > now() and a.deleted_at is null
                    and a.status = 'IN_PROGRESS' and a.consult_mode in ('AUDIO','VIDEO')
                """).param("hash", crypto.sha256Hex(token.substring(7))).query(Channel.class).optional()
                .orElseThrow(() -> new NotFoundException("Consultation session is unavailable"));
    }

    private void send(Channel channel, Target target, Input input) {
        if (!input.data().isObject() || input.data().toString().length() > MAX_SIGNAL_PAYLOAD) {
            throw new BusinessRuleException("CONSULT_SIGNAL_PAYLOAD", "The signal must be a WebRTC JSON object within the size limit");
        }
        var spec = bind("""
                insert into consultation_signals (tenant_id, appointment_id, target, kind, data)
                select :tenant, :appointment, :target, :kind, cast(:data as jsonb)
                where (select count(*) from consultation_signals where tenant_id = :tenant
                    and appointment_id = :appointment and target = :target) < 200
                """, channel, target);
        if (spec.param("kind", input.kind().name()).param("data", input.data().toString()).update() == 0) {
            throw new BusinessRuleException("CONSULT_SIGNAL_QUEUE", "Wait for the other participant to read their signals");
        }
    }

    private List<Signal> poll(Channel channel, Target target) {
        return bind("""
                with queued as (
                    select id from consultation_signals where tenant_id = :tenant and appointment_id = :appointment
                        and target = :target and created_at >= now() - interval '10 minutes'
                    order by id limit 50 for update skip locked
                ), removed as (
                    delete from consultation_signals s using queued where s.id = queued.id and s.tenant_id = :tenant
                    returning s.id, s.kind, s.data
                )
                select id, kind, data::text from removed order by id
                """, channel, target).query((row, index) -> {
            try {
                return new Signal(row.getLong("id"), row.getString("kind"), json.readTree(row.getString("data")));
            } catch (JsonProcessingException ex) {
                throw new IllegalStateException("Consultation signal is invalid", ex);
            }
        }).list();
    }

    private JdbcClient.StatementSpec bind(String sql, Channel channel, Target target) {
        return jdbc.sql(sql).param("tenant", channel.tenantId()).param("appointment", channel.appointmentId())
                .param("target", target.name());
    }

    private enum Target { DOCTOR, GUEST }
    private record Channel(long tenantId, long appointmentId) {}
    public record Signal(Long id, String kind, JsonNode data) {}
    public record Input(@NotNull RtcCallService.SignalKind kind, @NotNull JsonNode data) {}
}
