package com.agency.crm.common.jobs;

import com.agency.crm.auth.service.SessionService;
import com.agency.crm.chat.service.ChatService;
import com.agency.crm.chat.service.RtcCallService;
import com.agency.crm.common.tenant.Tenant;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.common.tenant.TenantService;
import com.agency.crm.hr.service.AttendanceService;
import com.agency.crm.inventory.service.StockService;
import com.agency.crm.prescription.service.PrescriptionService;
import com.agency.crm.refill.service.RefillService;
import com.agency.crm.reports.service.DailyMisService;
import com.agency.crm.sales.service.QuotationService;
import com.agency.crm.sales.service.VisitMeetingTargetService;
import com.agency.crm.support.service.ComplianceService;
import com.agency.crm.support.service.SupportTicketService;
import com.agency.crm.system.service.FileService;
import com.agency.crm.task.service.TaskService;
import com.agency.crm.telecaller.service.FollowUpService;
import com.agency.crm.telecaller.service.RecordingArchiveService;
import com.agency.crm.teleconsult.service.ConsultationSignalService;
import com.agency.crm.workplace.service.AnnouncementService;
import com.agency.crm.workplace.service.CelebrationService;
import com.agency.crm.workplace.service.PolicyService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.function.ToIntFunction;

@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name = "crm.jobs.enabled", havingValue = "true", matchIfMissing = true)
public class CrmJobScheduler {

    private static final String CRON_ZONE = "${crm.jobs.zone}";

    private final TenantService tenants;
    private final TransactionTemplate transactions;
    private final JdbcClient jdbc;
    private final FollowUpService followUps;
    private final TaskService tasks;
    private final QuotationService quotations;
    private final VisitMeetingTargetService salesTargets;
    private final AttendanceService attendance;
    private final RefillService refills;
    private final StockService stock;
    private final PrescriptionService prescriptions;
    private final SessionService sessions;
    private final FileService files;
    private final SupportTicketService tickets;
    private final ComplianceService compliance;
    private final DailyMisService mis;
    private final AnnouncementService announcements;
    private final PolicyService policies;
    private final CelebrationService celebrations;
    private final ChatService chat;
    private final RtcCallService voiceCalls;
    private final ConsultationSignalService consultationSignals;
    private final RecordingArchiveService recordings;

    @Bean
    static ThreadPoolTaskScheduler taskScheduler(@Value("${spring.task.scheduling.pool.size:4}") int poolSize) {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(poolSize);
        scheduler.setThreadNamePrefix("crm-jobs-");
        return scheduler;
    }

    @Scheduled(cron = "${crm.jobs.reminder-cron}", zone = CRON_ZONE)
    void reminders() {
        run("follow-up reminders", date -> followUps.sendDueReminders());
        run("missed follow-ups", date -> followUps.markMissed());
        run("task reminders", date -> tasks.sendDueReminders());
        run("support ticket SLA", date -> tickets.checkSla());
        run("missed voice and video calls", date -> voiceCalls.markMissed());
        run("expired consultation signals", date -> consultationSignals.cleanup());
    }

    @Scheduled(cron = "${crm.jobs.refill-task-cron}", zone = CRON_ZONE)
    void refillTasks() {
        run("refill reminders", refills::generateReminders);
        run("missed refills", refills::closeMissedCycles);
    }

    @Scheduled(cron = "${crm.jobs.expiry-alert-cron}", zone = CRON_ZONE)
    void expiry() {
        run("expired stock", stock::writeOffExpired);
        run("stock alerts", date -> stock.sendStockAlerts());
        run("expired prescriptions", prescriptions::expireLapsed);
        run("expired quotations", date -> quotations.expireOverdue());
        run("licence expiry", compliance::checkLicenses);
    }

    @Scheduled(cron = "${crm.jobs.daily-operations-cron}", zone = CRON_ZONE)
    void dailyOperations() {
        run("recurring tasks", tasks::spawnRecurringTasks);
        run("sales targets", date -> salesTargets.refreshActiveTargets());
        run("attendance absences", date -> attendance.markAbsentees(date.minusDays(1)));
        run("expired announcements", date -> announcements.expire());
        run("superseded policy versions", policies::supersedeVersions);
    }

    @Scheduled(cron = "${crm.jobs.mis-snapshot-cron}", zone = CRON_ZONE)
    void misSnapshot() {
        run("daily MIS snapshot", date -> mis.snapshot(date.minusDays(1)));
    }

    @Scheduled(cron = "${crm.jobs.celebration-cron}", zone = CRON_ZONE)
    void celebrations() {
        run("employee celebrations", celebrations::notifyToday);
    }

    @Scheduled(cron = "${crm.jobs.cleanup-cron}", zone = CRON_ZONE)
    void cleanup() {
        run("expired sessions", date -> sessions.purgeExpired(Instant.now()));
        run("call recording archive", date -> recordings.archiveDue());
        run("prescription file encryption", date -> files.encryptExistingPrescriptions());
        run("expired files", files::purgeExpired);
        run("expired chat messages", date -> chat.expire());
    }

    private void run(String job, ToIntFunction<LocalDate> work) {
        for (Tenant tenant : tenants.listRunnableTenants()) {
            try {
                LocalDate date = LocalDate.now(ZoneId.of(tenant.getTimezone()));
                Integer changed = TenantContext.callWith(tenant.getId(), () ->
                        transactions.execute(status -> tryLock(tenant.getId(), job) ? work.applyAsInt(date) : 0));
                if (changed != null && changed > 0) {
                    log.info("Job {} updated {} record(s) for tenant {}", job, changed, tenant.getId());
                }
            } catch (RuntimeException ex) {
                log.error("Job {} failed for tenant {}", job, tenant.getId(), ex);
            }
        }
    }

    private boolean tryLock(Long tenantId, String job) {
        return jdbc.sql("select pg_try_advisory_xact_lock(hashtextextended(:key, 0))")
                .param("key", "crm-job:" + tenantId + ":" + job)
                .query(Boolean.class).single();
    }
}
