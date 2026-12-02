package com.agency.crm.teleconsult.service;

import com.agency.crm.common.crypto.CryptoService;
import com.agency.crm.common.exception.AccessDeniedDataScopeException;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.security.DataScopeResolver;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.common.tenant.TenantService;
import com.agency.crm.patient.service.PatientService;
import com.agency.crm.prescription.entity.Doctor;
import com.agency.crm.prescription.repository.DoctorRepository;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import com.agency.crm.system.service.DocumentNumberService;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TeleconsultService {
    private static final String APPOINTMENT = """
            select id, appointment_no, patient_id, doctor_id, booked_by, scheduled_at, duration_minutes,
                consult_mode, status, fee, payment_status, doctor_payout, payout_status, started_at, ended_at
            from appointments where tenant_id = :tenant and deleted_at is null
            """;
    private static final String AVAILABILITY = """
            select id, doctor_id, day_of_week, specific_date, start_time, end_time, slot_minutes, consult_mode
            from doctor_availability where tenant_id = :tenant and doctor_id = :doctor
                and is_available and deleted_at is null
            """;

    private final JdbcClient jdbc;
    private final TenantService tenants;
    private final DoctorRepository doctors;
    private final PatientService patients;
    private final DataScopeResolver scopes;
    private final DocumentNumberService numbers;
    private final CryptoService crypto;
    private final AuditService audit;

    public List<Slot> availability(Long doctorId, LocalDate day) {
        requireDoctor(doctorId);
        return slotQuery(doctorId, day).query(Slot.class).list();
    }

    @Transactional
    public Slot addAvailability(Long doctorId, AvailabilityRequest input) {
        var doctor = requireDoctor(doctorId);
        requireDoctorOrAdmin(doctor);
        if ((input.dayOfWeek() == null) == (input.specificDate() == null)
                || !input.endTime().isAfter(input.startTime())
                || java.time.Duration.between(input.startTime(), input.endTime()).toMinutes() < input.slotMinutes()) {
            throw new BusinessRuleException("CONSULT_SLOT_INVALID", "Choose a date or weekday and a valid window");
        }
        lockDoctor(doctorId);
        boolean overlaps = sql("""
                select exists(select 1 from doctor_availability where tenant_id = :tenant and doctor_id = :doctor
                    and is_available and deleted_at is null
                    and day_of_week is not distinct from :weekday and specific_date is not distinct from :day
                    and start_time < :end and end_time > :start)
                """).param("doctor", doctorId).param("weekday", input.dayOfWeek(), Types.INTEGER)
                .param("day", input.specificDate(), Types.DATE).param("start", input.startTime())
                .param("end", input.endTime()).query(Boolean.class).single();
        if (overlaps) {
            throw new BusinessRuleException("CONSULT_SLOT_OVERLAP", "This availability overlaps an existing window");
        }
        return sql("""
                insert into doctor_availability (tenant_id, doctor_id, day_of_week, specific_date,
                    start_time, end_time, slot_minutes, consult_mode, created_by)
                values (:tenant, :doctor, :weekday, :day, :start, :end, :duration, :mode, :by)
                returning id, doctor_id, day_of_week, specific_date, start_time, end_time, slot_minutes, consult_mode
                """).param("doctor", doctorId).param("weekday", input.dayOfWeek(), Types.INTEGER)
                .param("day", input.specificDate(), Types.DATE).param("start", input.startTime()).param("end", input.endTime())
                .param("duration", input.slotMinutes()).param("mode", input.consultMode().name())
                .param("by", SecurityUtils.requireUserId()).query(Slot.class).single();
    }

    @Transactional
    public void removeAvailability(Long doctorId, Long slotId) {
        requireDoctorOrAdmin(requireDoctor(doctorId));
        lockDoctor(doctorId);
        int changed = sql("""
                update doctor_availability set is_available = false, updated_at = now(), deleted_at = now()
                where tenant_id = :tenant and doctor_id = :doctor and id = :id and deleted_at is null
                """).param("doctor", doctorId).param("id", slotId).update();
        if (changed == 0) {
            throw new NotFoundException("Availability", slotId);
        }
    }

    public List<Appointment> list(int limit) {
        var caller = SecurityUtils.requireUser();
        String filter = caller.isAdmin() ? "" : """
                and (booked_by = :caller or exists (select 1 from doctors d where d.tenant_id = :tenant
                   and d.id = appointments.doctor_id and d.user_id = :caller and d.deleted_at is null))
                """;
        return sql(APPOINTMENT + filter + " order by scheduled_at desc, id desc limit :limit")
                .param("caller", caller.getId()).param("limit", limit).query(Appointment.class).list();
    }

    public Appointment get(Long id) {
        Appointment found = appointment(id, false);
        assertAppointmentAccess(found);
        return found;
    }

    @Transactional
    public Appointment book(BookRequest input) {
        var doctor = requireDoctor(input.doctorId());
        var patient = patients.getEntity(input.patientId());
        scopes.assertCanAccessOwner(patient.getAssignedTo());
        lockDoctor(doctor.getId());
        var local = input.scheduledAt().atZoneSameInstant(zone());
        LocalTime at = local.toLocalTime();
        Slot window = slotQuery(doctor.getId(), local.toLocalDate()).query(Slot.class).list().stream()
                .filter(slot -> slot.consultMode().equals(input.consultMode().name())
                        && !at.isBefore(slot.startTime()) && !at.plusMinutes(slot.slotMinutes()).isAfter(slot.endTime())
                        && !at.plusMinutes(slot.slotMinutes()).isBefore(at)
                        && java.time.Duration.between(slot.startTime(), at).getSeconds() % (60L * slot.slotMinutes()) == 0
                        && at.getNano() == 0)
                .findFirst().orElseThrow(() -> new BusinessRuleException("CONSULT_SLOT_UNAVAILABLE",
                        "Choose an available appointment start time"));
        OffsetDateTime end = input.scheduledAt().plusMinutes(window.slotMinutes());
        boolean occupied = sql("""
                select exists(select 1 from appointments where tenant_id = :tenant and doctor_id = :doctor
                    and status in ('SCHEDULED','CONFIRMED','IN_PROGRESS') and deleted_at is null
                    and scheduled_at < :end and scheduled_at + make_interval(mins => duration_minutes) > :start)
                """).param("doctor", doctor.getId()).param("end", end).param("start", input.scheduledAt())
                .query(Boolean.class).single();
        if (occupied) {
            throw new BusinessRuleException("CONSULT_SLOT_TAKEN", "This consultation slot is already booked");
        }
        BigDecimal payout = doctor.getConsultationFee().multiply(doctor.getPayoutPercent())
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        Long id = sql("""
                insert into appointments (tenant_id, appointment_no, patient_id, doctor_id, scheduled_at,
                    duration_minutes, consult_mode, fee, doctor_payout, booked_by, created_by)
                values (:tenant, :number, :patient, :doctor, :start, :duration, :mode, :fee, :payout, :by, :by)
                returning id
                """).param("number", numbers.next("APPOINTMENT", "APT")).param("patient", input.patientId())
                .param("doctor", input.doctorId()).param("start", input.scheduledAt()).param("duration", window.slotMinutes())
                .param("mode", input.consultMode().name()).param("fee", doctor.getConsultationFee()).param("payout", payout)
                .param("by", SecurityUtils.requireUserId()).query(Long.class).single();
        audit.recordSensitive("Appointment", id, AuditLog.Action.CREATE, "Booked consultation");
        return appointment(id, false);
    }

    @Transactional
    public Appointment transition(Long id, Action action) {
        Appointment entry = appointment(id, true);
        assertAppointmentAccess(entry);
        String status = switch (action) {
            case CONFIRM -> {
                requireStatus(entry, "SCHEDULED");
                yield "CONFIRMED";
            }
            case START -> {
                requireTreatingDoctor(entry);
                requireStatus(entry, "SCHEDULED", "CONFIRMED");
                yield "IN_PROGRESS";
            }
            case COMPLETE -> {
                requireTreatingDoctor(entry);
                requireStatus(entry, "IN_PROGRESS");
                yield "COMPLETED";
            }
            case CANCEL -> {
                requireStatus(entry, "SCHEDULED", "CONFIRMED");
                yield "CANCELLED";
            }
            case NO_SHOW -> {
                requireTreatingDoctor(entry);
                requireStatus(entry, "SCHEDULED", "CONFIRMED");
                yield "NO_SHOW";
            }
        };
        sql("""
                update appointments set status = :status, updated_at = now(), version = version + 1,
                    started_at = case when :status = 'IN_PROGRESS' then now() else started_at end,
                    ended_at = case when :status in ('COMPLETED','CANCELLED','NO_SHOW') then now() else ended_at end,
                    join_token = case when :status in ('COMPLETED','CANCELLED','NO_SHOW') then null else join_token end
                where tenant_id = :tenant and id = :id
                """).param("status", status).param("id", id).update();
        audit.recordSensitive("Appointment", id, AuditLog.Action.STATUS_CHANGE, "Consultation moved to " + status);
        return appointment(id, false);
    }

    @Transactional
    public JoinLink issueLink(Long id) {
        Appointment entry = appointment(id, true);
        assertAppointmentAccess(entry);
        requireStatus(entry, "CONFIRMED", "IN_PROGRESS");
        OffsetDateTime expires = entry.scheduledAt().plusMinutes(entry.durationMinutes() + 30L);
        if (!expires.isAfter(OffsetDateTime.now())) {
            throw new BusinessRuleException("CONSULT_JOIN_WINDOW", "The consultation's join window has closed");
        }
        String token = crypto.randomToken(32);
        sql("""
                update appointments set join_token = :hash, join_token_expires_at = :expires, updated_at = now()
                where tenant_id = :tenant and id = :id
                """).param("hash", crypto.sha256Hex(token)).param("expires", expires).param("id", id).update();
        return new JoinLink(token, entry.scheduledAt().minusMinutes(15), expires);
    }

    @Transactional
    public GuestJoin redeem(String token) {
        String guestToken = crypto.randomToken(32);
        String hash = crypto.sha256Hex(guestToken);
        var joined = jdbc.sql("""
                update appointments set join_token = null, updated_at = now()
                where join_token = :link and join_token_expires_at > now()
                  and scheduled_at <= now() + interval '15 minutes'
                  and status in ('CONFIRMED','IN_PROGRESS') and deleted_at is null
                returning id, tenant_id, join_token_expires_at as expires_at, consult_mode
                """).param("link", crypto.sha256Hex(token)).query(Redeemed.class).optional()
                .orElseThrow(() -> new NotFoundException("Consultation link is unavailable or outside its join window"));
        jdbc.sql("""
                insert into consultation_guest_sessions (tenant_id, appointment_id, token_hash, expires_at)
                values (:tenant, :appointment, :hash, :expires)
                on conflict (appointment_id) do update set token_hash = excluded.token_hash, expires_at = excluded.expires_at
                """).param("tenant", joined.tenantId()).param("appointment", joined.id()).param("hash", hash)
                .param("expires", joined.expiresAt()).update();
        return new GuestJoin(joined.id(), joined.consultMode(), guestToken, joined.expiresAt());
    }

    @Transactional
    public Appointment payment(Long id, PaymentChange change) {
        if (!SecurityUtils.isAdmin() && !SecurityUtils.requireUser().hasPermission("PAYMENT_CREATE")) {
            throw new AccessDeniedDataScopeException();
        }
        Appointment current = appointment(id, true);
        if (change.payoutStatus() == PayoutStatus.PROCESSED && (!"COMPLETED".equals(current.status())
                || change.paymentStatus() != PaymentStatus.PAID && change.paymentStatus() != PaymentStatus.WAIVED)) {
            throw new BusinessRuleException("CONSULT_PAYOUT_PENDING", "Complete and settle the consultation before processing payout");
        }
        sql("""
                update appointments set payment_status = :payment, payout_status = :payout,
                    updated_at = now(), version = version + 1
                where tenant_id = :tenant and id = :id
                """).param("id", id).param("payment", change.paymentStatus().name())
                .param("payout", change.payoutStatus().name()).update();
        audit.record("Appointment", id, AuditLog.Action.UPDATE, "Updated consultation payment and payout");
        return appointment(id, false);
    }

    @Transactional
    public Notes saveNotes(Long id, NoteRequest note) {
        Appointment entry = appointment(id, true);
        requireTreatingDoctor(entry);
        requireStatus(entry, "IN_PROGRESS", "COMPLETED");
        if (note.ePrescriptionId() != null) {
            boolean sameCase = sql("""
                    select exists(select 1 from prescriptions where tenant_id = :tenant and id = :rx
                        and patient_id = :patient and doctor_id = :doctor and source = 'E_PRESCRIPTION' and deleted_at is null)
                    """).param("rx", note.ePrescriptionId()).param("patient", entry.patientId())
                    .param("doctor", entry.doctorId()).query(Boolean.class).single();
            if (!sameCase) {
                throw new BusinessRuleException("CONSULT_PRESCRIPTION", "Choose an e-prescription from this doctor and patient");
            }
        }
        int changed = sql("""
                insert into consultation_notes (tenant_id, appointment_id, patient_id, doctor_id,
                    chief_complaint_enc, history_enc, examination_enc, diagnosis_enc, advice_enc,
                    follow_up_after_days, e_prescription_id, is_locked, locked_at, created_by)
                values (:tenant, :id, :patient, :doctor, :complaint, :history, :exam, :diagnosis, :advice,
                    :followUp, :rx, :locked, case when :locked then now() end, :by)
                on conflict (appointment_id) do update set
                    chief_complaint_enc = excluded.chief_complaint_enc, history_enc = excluded.history_enc,
                    examination_enc = excluded.examination_enc, diagnosis_enc = excluded.diagnosis_enc,
                    advice_enc = excluded.advice_enc, follow_up_after_days = excluded.follow_up_after_days,
                    e_prescription_id = excluded.e_prescription_id, is_locked = excluded.is_locked,
                    locked_at = excluded.locked_at, updated_at = now(), version = consultation_notes.version + 1
                where consultation_notes.tenant_id = :tenant and not consultation_notes.is_locked
                """).param("id", id).param("patient", entry.patientId()).param("doctor", entry.doctorId())
                .param("complaint", encrypt(note.chiefComplaint())).param("history", encrypt(note.history()))
                .param("exam", encrypt(note.examination())).param("diagnosis", encrypt(note.diagnosis()))
                .param("advice", encrypt(note.advice())).param("followUp", note.followUpAfterDays(), Types.INTEGER)
                .param("rx", note.ePrescriptionId(), Types.BIGINT).param("locked", note.lock())
                .param("by", SecurityUtils.requireUserId()).update();
        if (changed == 0) {
            throw new BusinessRuleException("CONSULT_NOTES_LOCKED", "Final consultation notes cannot be changed");
        }
        audit.recordSensitive("ConsultationNotes", id, AuditLog.Action.UPDATE, "Saved consultation notes");
        return loadNotes(id);
    }

    public Notes notes(Long id) {
        requireTreatingDoctor(appointment(id, false));
        Notes notes = loadNotes(id);
        audit.recordSensitive("ConsultationNotes", id, AuditLog.Action.VIEW_SENSITIVE, "Viewed consultation notes");
        return notes;
    }

    private String encrypt(String value) {
        if (value != null && value.startsWith("enc:v1:")) {
            throw new BusinessRuleException("CONSULT_NOTE_VALUE", "Enter plain text for consultation notes");
        }
        return crypto.encrypt(value);
    }

    private Notes loadNotes(Long id) {
        return sql("""
                select chief_complaint_enc, history_enc, examination_enc, diagnosis_enc, advice_enc,
                    follow_up_after_days, e_prescription_id, is_locked
                from consultation_notes where tenant_id = :tenant and appointment_id = :id and deleted_at is null
                """).param("id", id).query((row, index) -> new Notes(
                        crypto.decrypt(row.getString("chief_complaint_enc")), crypto.decrypt(row.getString("history_enc")),
                        crypto.decrypt(row.getString("examination_enc")), crypto.decrypt(row.getString("diagnosis_enc")),
                        crypto.decrypt(row.getString("advice_enc")), row.getObject("follow_up_after_days", Integer.class),
                        row.getObject("e_prescription_id", Long.class), row.getBoolean("is_locked")))
                .optional().orElseThrow(() -> new NotFoundException("Consultation notes", id));
    }

    private JdbcClient.StatementSpec slotQuery(Long id, LocalDate day) {
        return sql(AVAILABILITY + """
                and (specific_date = :day or (specific_date is null and day_of_week = :weekday
                    and not exists (select 1 from doctor_availability specific
                        where specific.tenant_id = :tenant and specific.doctor_id = :doctor
                        and specific.specific_date = :day and specific.deleted_at is null)))
                order by start_time, id
                """).param("doctor", id).param("day", day).param("weekday", day.getDayOfWeek().getValue());
    }

    private Doctor requireDoctor(Long id) {
        return doctors.findByIdAndDeletedAtIsNull(id).filter(d -> d.isActive() && d.isVerified())
                .orElseThrow(() -> new NotFoundException("Verified doctor", id));
    }

    private void requireDoctorOrAdmin(Doctor doctor) {
        if (!SecurityUtils.isAdmin() && !Objects.equals(SecurityUtils.requireUserId(), doctor.getUserId())) {
            throw new AccessDeniedDataScopeException();
        }
    }

    private void requireTreatingDoctor(Appointment entry) {
        if (!Objects.equals(SecurityUtils.requireUserId(), requireDoctor(entry.doctorId()).getUserId())) {
            throw new AccessDeniedDataScopeException();
        }
    }

    private void assertAppointmentAccess(Appointment entry) {
        var caller = SecurityUtils.requireUser();
        if (!caller.isAdmin() && !caller.getId().equals(entry.bookedBy())
                && !Objects.equals(caller.getId(), requireDoctor(entry.doctorId()).getUserId())) {
            throw new AccessDeniedDataScopeException();
        }
    }

    private void requireStatus(Appointment entry, String... expected) {
        if (!List.of(expected).contains(entry.status())) {
            throw new BusinessRuleException("CONSULT_STATUS", "This action is unavailable in the current appointment status");
        }
    }

    private Appointment appointment(Long id, boolean lock) {
        return sql(APPOINTMENT + " and id = :id" + (lock ? " for update" : ""))
                .param("id", id).query(Appointment.class).optional().orElseThrow(() -> new NotFoundException("Appointment", id));
    }

    private void lockDoctor(Long doctor) {
        jdbc.sql("select pg_advisory_xact_lock(hashtextextended(:key, 0))")
                .param("key", "crm:doctor-slot:" + TenantContext.require() + ":" + doctor)
                .query((row, index) -> true).single();
    }

    private ZoneId zone() {
        return ZoneId.of(tenants.getById(TenantContext.require()).getTimezone());
    }

    private JdbcClient.StatementSpec sql(String statement) {
        return jdbc.sql(statement).param("tenant", TenantContext.require());
    }

    public enum Mode { VIDEO, AUDIO, CHAT, IN_PERSON }
    public enum Action { CONFIRM, START, COMPLETE, CANCEL, NO_SHOW }
    public enum PaymentStatus { PENDING, PAID, WAIVED, REFUNDED }
    public enum PayoutStatus { PENDING, PROCESSED, HELD }

    public record AvailabilityRequest(@Min(1) @Max(7) Integer dayOfWeek, LocalDate specificDate,
            @NotNull LocalTime startTime, @NotNull LocalTime endTime, @Min(5) @Max(180) int slotMinutes,
            @NotNull Mode consultMode) {}
    public record Slot(Long id, Long doctorId, Integer dayOfWeek, LocalDate specificDate,
                       LocalTime startTime, LocalTime endTime, int slotMinutes, String consultMode) {}
    public record BookRequest(@NotNull @Positive Long doctorId, @NotNull @Positive Long patientId,
                              @NotNull @Future OffsetDateTime scheduledAt, @NotNull Mode consultMode) {}
    public record Appointment(Long id, String appointmentNo, Long patientId, Long doctorId, Long bookedBy,
            OffsetDateTime scheduledAt, int durationMinutes, String consultMode, String status, BigDecimal fee,
            String paymentStatus, BigDecimal doctorPayout, String payoutStatus, OffsetDateTime startedAt, OffsetDateTime endedAt) {}
    public record PaymentChange(@NotNull PaymentStatus paymentStatus, @NotNull PayoutStatus payoutStatus) {}
    public record JoinLink(String token, OffsetDateTime validFrom, OffsetDateTime expiresAt) {}
    public record GuestJoin(Long appointmentId, String mode, String sessionToken, OffsetDateTime expiresAt) {}
    private record Redeemed(Long id, Long tenantId, OffsetDateTime expiresAt, String consultMode) {}
    public record NoteRequest(@Size(max = 4000) String chiefComplaint, @Size(max = 12000) String history,
            @Size(max = 12000) String examination, @Size(max = 12000) String diagnosis, @Size(max = 12000) String advice,
            @Min(1) @Max(365) Integer followUpAfterDays, @Positive Long ePrescriptionId, boolean lock) {}
    public record Notes(String chiefComplaint, String history, String examination, String diagnosis, String advice,
                        Integer followUpAfterDays, Long ePrescriptionId, boolean locked) {}
}
