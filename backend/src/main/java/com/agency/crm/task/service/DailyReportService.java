package com.agency.crm.task.service;

import com.agency.crm.auth.entity.User;
import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.notification.NotificationService;
import com.agency.crm.common.security.DataScopeResolver;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.communication.entity.Notification;
import com.agency.crm.lead.repository.LeadRepository;
import com.agency.crm.order.repository.OrderRepository;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import com.agency.crm.task.dto.TaskDtos.DailyReportRequest;
import com.agency.crm.task.dto.TaskDtos.DailyReportResponse;
import com.agency.crm.task.dto.TaskDtos.DsrPrefill;
import com.agency.crm.task.dto.TaskDtos.ReviewDsrRequest;
import com.agency.crm.task.entity.DailyReport;
import com.agency.crm.task.repository.DailyReportRepository;
import com.agency.crm.telecaller.repository.CallLogRepository;
import com.agency.crm.telecaller.service.FollowUpService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * Daily work report (blueprint module 7, screens TK-06 and TK-07).
 *
 * <p>The activity counters are computed from real data and then frozen on the
 * row, so a submitted report keeps the numbers it was submitted with.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class DailyReportService {

    private final DailyReportRepository reportRepository;
    private final CallLogRepository callLogRepository;
    private final LeadRepository leadRepository;
    private final OrderRepository orderRepository;
    private final FollowUpService followUpService;
    private final TaskService taskService;
    private final UserRepository userRepository;
    private final DataScopeResolver dataScopeResolver;
    private final NotificationService notificationService;
    private final AuditService auditService;

    /** Auto-filled counts for the DSR form (blueprint: "auto-filled" summary). */
    public DsrPrefill prefill(LocalDate date) {
        Long userId = SecurityUtils.requireUserId();
        LocalDate target = date == null ? LocalDate.now() : date;
        Instant from = startOf(target);
        Instant to = endOf(target);

        long calls = callLogRepository.countByUserBetween(userId, from, to);
        long connected = callLogRepository.countConnectedByUserBetween(userId, from, to);
        long talkTime = callLogRepository.sumDurationByUserBetween(userId, from, to);
        long followUpsDone = followUpService.doneBetween(userId, from, to);
        long tasksCompleted = taskService.completedBetween(userId, from, to);
        long orders = orderRepository.countCreatedByUserBetween(userId, from, to);
        BigDecimal orderValue = orderRepository.sumValueByUserBetween(userId, from, to,
                com.agency.crm.order.entity.Order.Status.CANCELLED);

        return new DsrPrefill(target, (int) calls, (int) connected, (int) (talkTime / 60),
                0, (int) followUpsDone, (int) tasksCompleted, (int) orders,
                orderValue == null ? BigDecimal.ZERO : orderValue);
    }

    @Transactional
    public DailyReportResponse submit(DailyReportRequest request) {
        Long userId = SecurityUtils.requireUserId();
        LocalDate date = request.reportDate() == null ? LocalDate.now() : request.reportDate();

        if (date.isAfter(LocalDate.now())) {
            throw new BusinessRuleException("FUTURE_DATE", "A report cannot be filed for a future date");
        }

        DailyReport report = reportRepository
                .findByUserIdAndReportDateAndDeletedAtIsNull(userId, date)
                .orElseGet(DailyReport::new);

        if (report.getStatus() == DailyReport.Status.REVIEWED) {
            throw new BusinessRuleException("DSR_REVIEWED",
                    "This report has already been reviewed and cannot be changed");
        }

        DsrPrefill counts = prefill(date);

        report.setUserId(userId);
        report.setReportDate(date);
        report.setCallsMade(counts.callsMade());
        report.setCallsConnected(counts.callsConnected());
        report.setTalkTimeMinutes(counts.talkTimeMinutes());
        report.setLeadsAdded(counts.leadsAdded());
        report.setFollowUpsDone(counts.followUpsDone());
        report.setTasksCompleted(counts.tasksCompleted());
        report.setVisitsDone(request.visitsDone() == null ? 0 : request.visitsDone());
        report.setOrdersCreated(counts.ordersCreated());
        report.setOrderValue(counts.orderValue());
        report.setWorkSummary(request.workSummary().trim());
        report.setBlockers(request.blockers());
        report.setPlanForTomorrow(request.planForTomorrow());
        report.setStatus(DailyReport.Status.SUBMITTED);
        report.setSubmittedAt(Instant.now());

        DailyReport saved = reportRepository.save(report);
        notifyReviewer(saved);

        auditService.record("DailyReport", saved.getId(), AuditLog.Action.CREATE,
                "Submitted DSR for " + date);
        return toResponse(saved);
    }

    @Transactional
    public DailyReportResponse review(Long id, ReviewDsrRequest request) {
        DailyReport report = reportRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Daily report", id));

        if (report.getUserId().equals(SecurityUtils.currentUserId())) {
            throw new BusinessRuleException("SELF_REVIEW", "You cannot review your own report");
        }
        dataScopeResolver.assertCanAccessOwner(report.getUserId());

        report.setStatus(DailyReport.Status.REVIEWED);
        report.setReviewedBy(SecurityUtils.currentUserId());
        report.setReviewedAt(Instant.now());
        report.setReviewerComment(request.comment());
        DailyReport saved = reportRepository.save(report);

        notificationService.notify(report.getUserId(), Notification.Type.DSR_PENDING,
                "Your daily report was reviewed", request.comment(),
                "DAILY_REPORT", id, "/dsr/" + id, Notification.Severity.SUCCESS);

        auditService.record("DailyReport", id, AuditLog.Action.APPROVE,
                "Reviewed DSR: " + request.comment());
        return toResponse(saved);
    }

    public Page<DailyReportResponse> myReports(Pageable pageable) {
        return reportRepository.findByUserIdAndDeletedAtIsNullOrderByReportDateDesc(
                        SecurityUtils.requireUserId(), pageable)
                .map(this::toResponse);
    }

    public Page<DailyReportResponse> search(LocalDate from, LocalDate to,
                                            DailyReport.Status status, Pageable pageable) {
        LocalDate start = from == null ? LocalDate.now().minusDays(7) : from;
        LocalDate end = to == null ? LocalDate.now() : to;
        List<Long> userIds = dataScopeResolver.visibleUserIds().orElse(null);
        return reportRepository.search(start, end, userIds, status, pageable).map(this::toResponse);
    }

    public DailyReportResponse get(Long id) {
        DailyReport report = reportRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Daily report", id));
        if (!report.getUserId().equals(SecurityUtils.currentUserId())) {
            dataScopeResolver.assertCanAccessOwner(report.getUserId());
        }
        return toResponse(report);
    }

    /** Nightly job: nudge anyone who has not filed today's report. */
    @Transactional
    public int remindMissing(LocalDate date, List<Long> expectedUserIds) {
        List<Long> submitted = reportRepository.findSubmittedUserIds(date);
        int reminded = 0;
        for (Long userId : expectedUserIds) {
            if (submitted.contains(userId)) {
                continue;
            }
            boolean sent = notificationService.notifyOncePerDay(userId,
                    Notification.Type.DSR_PENDING, "Daily report pending",
                    "Please submit your work report for " + date, "DAILY_REPORT", null, "/dsr/new");
            if (sent) {
                reminded++;
            }
        }
        return reminded;
    }

    private void notifyReviewer(DailyReport report) {
        userRepository.findByIdAndDeletedAtIsNull(report.getUserId())
                .map(User::getReportingTo)
                .ifPresent(managerId -> notificationService.notify(managerId,
                        Notification.Type.DSR_PENDING,
                        userName(report.getUserId()) + " submitted a daily report",
                        "For " + report.getReportDate(), "DAILY_REPORT", report.getId(),
                        "/dsr/" + report.getId()));
    }

    private DailyReportResponse toResponse(DailyReport report) {
        return new DailyReportResponse(report.getId(), report.getUserId(),
                userName(report.getUserId()), report.getReportDate(), report.getCallsMade(),
                report.getCallsConnected(), report.getTalkTimeMinutes(), report.getLeadsAdded(),
                report.getFollowUpsDone(), report.getTasksCompleted(), report.getVisitsDone(),
                report.getOrdersCreated(), report.getOrderValue(), report.getWorkSummary(),
                report.getBlockers(), report.getPlanForTomorrow(), report.getStatus().name(),
                report.getReviewedBy(), userName(report.getReviewedBy()), report.getReviewedAt(),
                report.getReviewerComment(), report.getSubmittedAt());
    }

    private String userName(Long userId) {
        return userId == null ? null
                : userRepository.findByIdAndDeletedAtIsNull(userId).map(User::getName).orElse(null);
    }

    private Instant startOf(LocalDate date) {
        return date.atStartOfDay(ZoneId.systemDefault()).toInstant();
    }

    private Instant endOf(LocalDate date) {
        return date.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant();
    }
}
