package com.agency.crm.refill.service;

import com.agency.crm.auth.entity.User;
import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.DuplicateException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.security.DataScope;
import com.agency.crm.common.security.DataScopeResolver;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.inventory.entity.Medicine;
import com.agency.crm.inventory.repository.MedicineRepository;
import com.agency.crm.inventory.service.MedicineService;
import com.agency.crm.order.dto.OrderDtos.CreateOrderRequest;
import com.agency.crm.order.dto.OrderDtos.OrderItemRequest;
import com.agency.crm.order.dto.OrderDtos.OrderResponse;
import com.agency.crm.order.entity.Order;
import com.agency.crm.order.entity.OrderItem;
import com.agency.crm.order.event.OrderDeliveredEvent;
import com.agency.crm.order.service.OrderService;
import com.agency.crm.patient.entity.Patient;
import com.agency.crm.patient.repository.PatientRepository;
import com.agency.crm.patient.service.PatientService;
import com.agency.crm.refill.dto.RefillDtos.FromOrderRequest;
import com.agency.crm.refill.dto.RefillDtos.OutcomeRequest;
import com.agency.crm.refill.dto.RefillDtos.RefillDashboard;
import com.agency.crm.refill.dto.RefillDtos.RepeatOrderRequest;
import com.agency.crm.refill.dto.RefillDtos.RepeatOrderResponse;
import com.agency.crm.refill.dto.RefillDtos.ReminderResponse;
import com.agency.crm.refill.dto.RefillDtos.ScheduleRequest;
import com.agency.crm.refill.dto.RefillDtos.ScheduleResponse;
import com.agency.crm.refill.entity.AdherenceLog;
import com.agency.crm.refill.entity.RefillSchedule;
import com.agency.crm.refill.entity.ReminderLog;
import com.agency.crm.refill.repository.AdherenceLogRepository;
import com.agency.crm.refill.repository.RefillScheduleRepository;
import com.agency.crm.refill.repository.ReminderLogRepository;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import com.agency.crm.system.service.SettingsService;
import com.agency.crm.task.dto.TaskDtos.UpdateTaskStatusRequest;
import com.agency.crm.task.entity.Task;
import com.agency.crm.task.service.TaskService;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Refill schedules and reminder follow-up (blueprint module 16).
 *
 * <p>Each chronic medicine a patient takes gets a schedule. A daily job opens a
 * task for the assigned agent a few days before the refill is due, the agent logs
 * the outcome, and a delivered order moves the schedule to its next cycle.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class RefillService {

    private static final Set<Integer> CYCLES = Set.of(7, 15, 30, 45, 60, 90);

    private final RefillScheduleRepository scheduleRepository;
    private final ReminderLogRepository reminderRepository;
    private final AdherenceLogRepository adherenceRepository;
    private final PatientRepository patientRepository;
    private final MedicineRepository medicineRepository;
    private final UserRepository userRepository;
    private final PatientService patientService;
    private final MedicineService medicineService;
    private final OrderService orderService;
    private final TaskService taskService;
    private final DataScopeResolver dataScopeResolver;
    private final SettingsService settingsService;
    private final AuditService auditService;

    // ------------------------------------------------------------ schedules

    public Page<ScheduleResponse> search(RefillSchedule.Status status, Long assignedTo, Long patientId,
                                         LocalDate dueOnOrBefore, Pageable pageable) {
        Specification<RefillSchedule> specification = (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(builder.isNull(root.get("deletedAt")));
            if (assignedTo != null) {
                dataScopeResolver.assertCanAccessOwner(assignedTo);
                predicates.add(builder.equal(root.get("assignedTo"), assignedTo));
            } else {
                dataScopeResolver.visibleUserIds().ifPresent(ids -> predicates.add(ids.isEmpty()
                        ? builder.disjunction() : root.get("assignedTo").in(ids)));
            }
            if (status != null) {
                predicates.add(builder.equal(root.get("status"), status));
            }
            if (patientId != null) {
                predicates.add(builder.equal(root.get("patientId"), patientId));
            }
            if (dueOnOrBefore != null) {
                predicates.add(builder.lessThanOrEqualTo(root.get("nextRefillDate"), dueOnOrBefore));
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };
        Pageable sorted = pageable.getSort().isSorted() ? pageable
                : org.springframework.data.domain.PageRequest.of(pageable.getPageNumber(),
                        pageable.getPageSize(),
                        org.springframework.data.domain.Sort.by("nextRefillDate").ascending());
        Page<RefillSchedule> page = scheduleRepository.findAll(specification, sorted);
        List<ScheduleResponse> items = toResponses(page.getContent());
        return new PageImpl<>(items, sorted, page.getTotalElements());
    }

    public List<ScheduleResponse> forPatient(Long patientId) {
        Patient patient = patientService.getEntity(patientId);
        dataScopeResolver.assertCanAccessOwner(patient.getAssignedTo());
        return toResponses(scheduleRepository
                .findByPatientIdAndDeletedAtIsNullOrderByNextRefillDateAsc(patientId));
    }

    public ScheduleResponse get(Long id) {
        RefillSchedule schedule = require(id);
        assertAccess(schedule);
        return toResponses(List.of(schedule)).get(0);
    }

    @Transactional
    public ScheduleResponse create(ScheduleRequest request) {
        Patient patient = patientService.getEntity(request.patientId());
        dataScopeResolver.assertCanAccessOwner(patient.getAssignedTo());
        Medicine medicine = medicineService.getEntity(request.medicineId());
        int cycle = validateCycle(request.cycleDays());

        RefillSchedule schedule = scheduleRepository
                .findByPatientIdAndMedicineId(patient.getId(), medicine.getId()).orElse(null);
        if (schedule != null && schedule.getDeletedAt() == null) {
            throw new DuplicateException("A refill schedule already exists for this patient and medicine",
                    "medicineId", medicine.getId(), schedule.getId());
        }
        if (schedule == null) {
            schedule = new RefillSchedule();
            schedule.setPatientId(patient.getId());
            schedule.setMedicineId(medicine.getId());
        } else {
            // The row was soft deleted earlier. Bring it back instead of breaking the unique key.
            schedule.setDeletedAt(null);
            schedule.setStatus(RefillSchedule.Status.ACTIVE);
            schedule.setStopReason(null);
            schedule.setTotalCyclesDone(0);
            schedule.setMissedCycles(0);
            schedule.setLastTaskCreatedOn(null);
        }

        schedule.setPrescriptionId(request.prescriptionId());
        schedule.setCycleDays(cycle);
        schedule.setQuantityPerCycle(request.quantityPerCycle() == null ? 1 : request.quantityPerCycle());
        schedule.setLastDispensedOn(request.lastDispensedOn());
        schedule.setNextRefillDate(request.nextRefillDate() != null ? request.nextRefillDate()
                : (request.lastDispensedOn() != null ? request.lastDispensedOn() : LocalDate.now())
                        .plusDays(cycle));
        schedule.setReminderLeadDays(request.reminderLeadDays() != null ? request.reminderLeadDays()
                : settingsService.getInt("refill.reminder_lead_days", 3));
        schedule.setAssignedTo(firstNonNull(request.assignedTo(), patient.getAssignedTo(),
                SecurityUtils.currentUserId()));
        schedule.setNotes(request.notes());

        RefillSchedule saved = scheduleRepository.save(schedule);
        auditService.record("RefillSchedule", saved.getId(), AuditLog.Action.CREATE,
                "Refill schedule for " + medicine.getBrandName() + ", every " + cycle + " days");
        return toResponses(List.of(saved)).get(0);
    }

    /** Creates schedules for every line of a delivered order, usually for a chronic patient. */
    @Transactional
    public List<ScheduleResponse> createFromOrder(Long orderId, FromOrderRequest request) {
        Order order = orderService.requireOrder(orderId);
        Patient patient = patientService.getEntity(order.getPatientId());
        dataScopeResolver.assertCanAccessOwner(patient.getAssignedTo());
        int cycle = validateCycle(request == null ? null : request.cycleDays());
        LocalDate dispensed = order.getDeliveredAt() != null
                ? order.getDeliveredAt().atZone(ZoneId.systemDefault()).toLocalDate() : LocalDate.now();

        List<RefillSchedule> created = new ArrayList<>();
        for (OrderItem item : orderService.items(orderId)) {
            Optional<RefillSchedule> existing = scheduleRepository
                    .findByPatientIdAndMedicineId(patient.getId(), item.getMedicineId());
            if (existing.isPresent() && existing.get().getDeletedAt() == null) {
                continue;
            }
            RefillSchedule schedule = existing.orElseGet(RefillSchedule::new);
            schedule.setDeletedAt(null);
            schedule.setPatientId(patient.getId());
            schedule.setMedicineId(item.getMedicineId());
            schedule.setPrescriptionId(order.getPrescriptionId());
            schedule.setLastOrderId(order.getId());
            schedule.setCycleDays(cycle);
            schedule.setQuantityPerCycle(Math.max(1, item.getQuantity()));
            schedule.setLastDispensedOn(dispensed);
            schedule.setNextRefillDate(dispensed.plusDays(cycle));
            schedule.setReminderLeadDays(settingsService.getInt("refill.reminder_lead_days", 3));
            schedule.setAssignedTo(firstNonNull(request == null ? null : request.assignedTo(),
                    patient.getAssignedTo(), SecurityUtils.currentUserId()));
            schedule.setStatus(RefillSchedule.Status.ACTIVE);
            created.add(scheduleRepository.save(schedule));
        }
        return toResponses(created);
    }

    @Transactional
    public ScheduleResponse update(Long id, ScheduleRequest request) {
        RefillSchedule schedule = require(id);
        assertAccess(schedule);

        boolean cycleChanged = false;
        if (request.cycleDays() != null) {
            int cycle = validateCycle(request.cycleDays());
            cycleChanged = cycle != schedule.getCycleDays();
            schedule.setCycleDays(cycle);
        }
        if (request.quantityPerCycle() != null) {
            schedule.setQuantityPerCycle(request.quantityPerCycle());
        }
        if (request.prescriptionId() != null) {
            schedule.setPrescriptionId(request.prescriptionId());
        }
        if (request.reminderLeadDays() != null) {
            schedule.setReminderLeadDays(request.reminderLeadDays());
        }
        if (request.assignedTo() != null) {
            schedule.setAssignedTo(request.assignedTo());
        }
        if (request.nextRefillDate() != null) {
            schedule.setNextRefillDate(request.nextRefillDate());
            schedule.setLastTaskCreatedOn(null);
        } else if (cycleChanged && schedule.getLastDispensedOn() != null) {
            schedule.setNextRefillDate(schedule.getLastDispensedOn().plusDays(schedule.getCycleDays()));
        }
        schedule.setNotes(request.notes());
        return toResponses(List.of(scheduleRepository.save(schedule))).get(0);
    }

    @Transactional
    public ScheduleResponse pause(Long id) {
        RefillSchedule schedule = require(id);
        assertAccess(schedule);
        if (schedule.getStatus() != RefillSchedule.Status.ACTIVE) {
            throw new BusinessRuleException("INVALID_STATE", "Only an active schedule can be paused");
        }
        schedule.setStatus(RefillSchedule.Status.PAUSED);
        return toResponses(List.of(scheduleRepository.save(schedule))).get(0);
    }

    @Transactional
    public ScheduleResponse resume(Long id) {
        RefillSchedule schedule = require(id);
        assertAccess(schedule);
        if (schedule.getStatus() != RefillSchedule.Status.PAUSED) {
            throw new BusinessRuleException("INVALID_STATE", "Only a paused schedule can be resumed");
        }
        schedule.setStatus(RefillSchedule.Status.ACTIVE);
        // Do not pester the patient for a date that passed while the schedule was paused.
        if (schedule.getNextRefillDate().isBefore(LocalDate.now())) {
            schedule.setNextRefillDate(LocalDate.now().plusDays(schedule.getReminderLeadDays()));
        }
        schedule.setLastTaskCreatedOn(null);
        return toResponses(List.of(scheduleRepository.save(schedule))).get(0);
    }

    @Transactional
    public ScheduleResponse stop(Long id, String reason) {
        RefillSchedule schedule = require(id);
        assertAccess(schedule);
        stopInternal(schedule, reason);
        return toResponses(List.of(schedule)).get(0);
    }

    @Transactional
    public void delete(Long id) {
        RefillSchedule schedule = require(id);
        assertAccess(schedule);
        schedule.setDeletedAt(Instant.now());
        scheduleRepository.save(schedule);
        auditService.record("RefillSchedule", id, AuditLog.Action.DELETE, "Deleted refill schedule");
    }

    private void stopInternal(RefillSchedule schedule, String reason) {
        schedule.setStatus(RefillSchedule.Status.STOPPED);
        schedule.setStopReason(reason);
        scheduleRepository.save(schedule);
        auditService.record("RefillSchedule", schedule.getId(), AuditLog.Action.STATUS_CHANGE,
                "Stopped: " + reason);
    }

    // ------------------------------------------------------------- reminders

    /**
     * Daily job body: opens a reminder log and a task for every schedule whose
     * reminder window has opened. Safe to run twice, since each (schedule, due
     * date) pair is only reminded once.
     */
    @Transactional
    public int generateReminders(LocalDate today) {
        Long tenantId = TenantContext.require();
        int created = 0;
        for (RefillSchedule schedule : scheduleRepository.findReminderDue(tenantId, today)) {
            try {
                if (openReminder(schedule, today)) {
                    created++;
                }
            } catch (RuntimeException ex) {
                log.warn("Could not create the refill reminder for schedule {}: {}",
                        schedule.getId(), ex.getMessage());
            }
        }
        log.info("Refill reminders for {}: {} created", today, created);
        return created;
    }

    private boolean openReminder(RefillSchedule schedule, LocalDate today) {
        LocalDate dueDate = schedule.getNextRefillDate();
        if (reminderRepository.findByRefillScheduleIdAndDueDateAndReminderType(schedule.getId(), dueDate,
                ReminderLog.ReminderType.REFILL_CALL).isPresent()) {
            schedule.setLastTaskCreatedOn(today);
            scheduleRepository.save(schedule);
            return false;
        }
        Long assignee = firstNonNull(schedule.getAssignedTo(), defaultAssignee());
        if (assignee == null) {
            log.warn("Refill schedule {} has no assignee and no default is configured", schedule.getId());
            return false;
        }

        Patient patient = patientService.getEntity(schedule.getPatientId());
        Medicine medicine = medicineService.getEntity(schedule.getMedicineId());
        long daysLeft = ChronoUnit.DAYS.between(today, dueDate);

        Instant dueAt = dueDate.atStartOfDay(ZoneId.systemDefault()).toInstant();
        if (dueAt.isBefore(Instant.now())) {
            dueAt = Instant.now().plus(4, ChronoUnit.HOURS);
        }
        String title = "Refill call: " + patient.getName() + " - " + medicine.getBrandName();
        String description = "%s needs %d x %s by %s (%s). Last dispensed: %s. Phone: %s."
                .formatted(patient.getName(), schedule.getQuantityPerCycle(), medicine.getBrandName(),
                        dueDate, daysLeft <= 0 ? "due now" : "in " + daysLeft + " days",
                        schedule.getLastDispensedOn() == null ? "not recorded" : schedule.getLastDispensedOn(),
                        patient.getPhone());
        Task task = taskService.createSystemTask(title, description, assignee, Task.TaskType.REFILL,
                daysLeft <= 0 ? Task.Priority.HIGH : Task.Priority.MEDIUM, dueAt,
                "REFILL_SCHEDULE", schedule.getId());

        ReminderLog logEntry = new ReminderLog();
        logEntry.setRefillScheduleId(schedule.getId());
        logEntry.setPatientId(patient.getId());
        logEntry.setReminderType(ReminderLog.ReminderType.REFILL_CALL);
        logEntry.setDueDate(dueDate);
        logEntry.setTaskId(task.getId());
        logEntry.setAssignedTo(assignee);
        logEntry.setStatus(ReminderLog.Status.PENDING);
        reminderRepository.save(logEntry);

        schedule.setLastTaskCreatedOn(today);
        scheduleRepository.save(schedule);
        return true;
    }

    public Page<ReminderResponse> reminders(ReminderLog.Status status, Long assignedTo, Pageable pageable) {
        ReminderLog.Status effective = status == null ? ReminderLog.Status.PENDING : status;
        Long owner = assignedTo;
        if (owner == null && SecurityUtils.currentScope() == DataScope.OWN) {
            owner = SecurityUtils.currentUserId();
        }
        Page<ReminderLog> page;
        if (owner != null) {
            dataScopeResolver.assertCanAccessOwner(owner);
            page = reminderRepository.findByAssignedToAndStatusAndDeletedAtIsNullOrderByDueDateAsc(
                    owner, effective, pageable);
        } else {
            page = reminderRepository.findByStatusAndDeletedAtIsNullOrderByDueDateAsc(effective, pageable);
        }
        return new PageImpl<>(toReminderResponses(page.getContent()), pageable, page.getTotalElements());
    }

    public List<ReminderResponse> remindersForPatient(Long patientId) {
        Patient patient = patientService.getEntity(patientId);
        dataScopeResolver.assertCanAccessOwner(patient.getAssignedTo());
        return toReminderResponses(
                reminderRepository.findByPatientIdAndDeletedAtIsNullOrderByDueDateDesc(patientId));
    }

    @Transactional
    public ReminderResponse logOutcome(Long reminderId, OutcomeRequest request) {
        ReminderLog entry = reminderRepository.findByIdAndDeletedAtIsNull(reminderId)
                .orElseThrow(() -> new NotFoundException("Reminder", reminderId));
        dataScopeResolver.assertCanAccessOwner(entry.getAssignedTo());
        if (entry.getStatus() == ReminderLog.Status.CONVERTED) {
            throw new BusinessRuleException("ALREADY_CONVERTED", "This reminder already led to an order");
        }

        ReminderLog.Outcome outcome;
        try {
            outcome = ReminderLog.Outcome.valueOf(request.outcome().trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleException("INVALID_OUTCOME", "Unknown outcome: " + request.outcome());
        }

        RefillSchedule schedule = entry.getRefillScheduleId() == null ? null
                : scheduleRepository.findByIdAndDeletedAtIsNull(entry.getRefillScheduleId()).orElse(null);

        entry.setOutcome(outcome);
        entry.setOutcomeNotes(request.notes());
        entry.setContactedAt(Instant.now());
        entry.setCallLogId(request.callLogId());

        boolean closeTask = true;
        switch (outcome) {
            case ORDER_PLACED -> {
                if (request.orderId() == null) {
                    throw new BusinessRuleException("ORDER_REQUIRED",
                            "Give the order that was placed so the reminder can be linked to it");
                }
                Order order = orderService.requireOrder(request.orderId());
                if (!order.getPatientId().equals(entry.getPatientId())) {
                    throw new BusinessRuleException("ORDER_MISMATCH",
                            "That order belongs to a different patient");
                }
                entry.setOrderId(order.getId());
                entry.setStatus(ReminderLog.Status.CONVERTED);
                if (schedule != null) {
                    schedule.setLastOrderId(order.getId());
                }
            }
            case WILL_ORDER_LATER -> {
                entry.setStatus(ReminderLog.Status.CONTACTED);
                closeTask = false;
                if (request.callBackOn() != null && entry.getAssignedTo() != null) {
                    taskService.createSystemTask("Call back for refill (patient asked to ring later)",
                            "Patient said they will order later. " + nullToEmpty(request.notes()),
                            entry.getAssignedTo(), Task.TaskType.REFILL, Task.Priority.MEDIUM,
                            request.callBackOn().atStartOfDay(ZoneId.systemDefault()).toInstant(),
                            "REFILL_SCHEDULE", entry.getRefillScheduleId());
                }
            }
            case NOT_REACHABLE -> {
                entry.setStatus(ReminderLog.Status.FAILED);
                closeTask = false;
            }
            case NOT_REQUIRED -> {
                entry.setStatus(ReminderLog.Status.SKIPPED);
                if (schedule != null) {
                    // Skip this cycle, ask again next time.
                    schedule.setNextRefillDate(schedule.getNextRefillDate().plusDays(schedule.getCycleDays()));
                    schedule.setLastTaskCreatedOn(null);
                }
            }
            case SWITCHED_PHARMACY, DOCTOR_STOPPED, DECEASED -> {
                entry.setStatus(ReminderLog.Status.SKIPPED);
                if (schedule != null) {
                    stopInternal(schedule, outcome.name().replace('_', ' ').toLowerCase());
                }
            }
        }

        if (schedule != null) {
            scheduleRepository.save(schedule);
        }
        ReminderLog saved = reminderRepository.save(entry);
        if (closeTask && saved.getTaskId() != null) {
            closeTask(saved.getTaskId(), "Reminder outcome: " + outcome);
        }
        return toReminderResponses(List.of(saved)).get(0);
    }

    private void closeTask(Long taskId, String note) {
        try {
            taskService.updateStatus(taskId, new UpdateTaskStatusRequest("DONE", note));
        } catch (RuntimeException ex) {
            log.debug("Task {} could not be closed with the reminder: {}", taskId, ex.getMessage());
        }
    }

    // ---------------------------------------------------------- repeat order

    /** One click: turns the due schedules of a patient into a single draft (or confirmed) order. */
    @Transactional
    public RepeatOrderResponse repeatOrder(RepeatOrderRequest request) {
        Patient patient = patientService.getEntity(request.patientId());
        dataScopeResolver.assertCanAccessOwner(patient.getAssignedTo());

        List<RefillSchedule> schedules = new ArrayList<>();
        if (request.scheduleIds() == null || request.scheduleIds().isEmpty()) {
            LocalDate today = LocalDate.now();
            for (RefillSchedule schedule : scheduleRepository
                    .findByPatientIdAndDeletedAtIsNullOrderByNextRefillDateAsc(patient.getId())) {
                if (schedule.getStatus() == RefillSchedule.Status.ACTIVE
                        && !schedule.reminderDate().isAfter(today)) {
                    schedules.add(schedule);
                }
            }
        } else {
            for (Long scheduleId : request.scheduleIds()) {
                RefillSchedule schedule = require(scheduleId);
                if (!schedule.getPatientId().equals(patient.getId())) {
                    throw new BusinessRuleException("SCHEDULE_MISMATCH",
                            "Schedule " + scheduleId + " belongs to a different patient");
                }
                if (schedule.getStatus() != RefillSchedule.Status.ACTIVE) {
                    throw new BusinessRuleException("SCHEDULE_NOT_ACTIVE",
                            "Schedule " + scheduleId + " is " + schedule.getStatus());
                }
                schedules.add(schedule);
            }
        }
        if (schedules.isEmpty()) {
            throw new BusinessRuleException("NOTHING_DUE", "This patient has no refill that is due");
        }

        Set<Long> prescriptionIds = schedules.stream().map(RefillSchedule::getPrescriptionId)
                .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Long prescriptionId = prescriptionIds.size() == 1 ? prescriptionIds.iterator().next() : null;

        List<OrderItemRequest> items = schedules.stream()
                .map(s -> new OrderItemRequest(s.getMedicineId(), s.getQuantityPerCycle(),
                        null, null, null, null))
                .toList();
        // The Rx gate still applies: a Schedule H item without a valid prescription is refused here.
        OrderResponse order = orderService.create(new CreateOrderRequest(patient.getId(), null,
                request.addressId(), null, prescriptionId, null, "REFILL", "REFILL_JOB", items,
                null, null, null, null,
                request.notes() == null ? "Created from refill reminder" : request.notes(),
                request.confirmNow()));

        List<Long> linked = new ArrayList<>();
        for (RefillSchedule schedule : schedules) {
            schedule.setLastOrderId(order.id());
            scheduleRepository.save(schedule);
            linked.add(schedule.getId());
            reminderRepository.findByRefillScheduleIdAndDueDateAndReminderType(schedule.getId(),
                    schedule.getNextRefillDate(), ReminderLog.ReminderType.REFILL_CALL)
                    .filter(r -> r.getStatus() == ReminderLog.Status.PENDING
                            || r.getStatus() == ReminderLog.Status.CONTACTED)
                    .ifPresent(r -> {
                        r.setStatus(ReminderLog.Status.CONVERTED);
                        r.setOutcome(ReminderLog.Outcome.ORDER_PLACED);
                        r.setOrderId(order.id());
                        r.setContactedAt(Instant.now());
                        reminderRepository.save(r);
                        if (r.getTaskId() != null) {
                            closeTask(r.getTaskId(), "Repeat order " + order.orderNo() + " created");
                        }
                    });
        }
        auditService.record("Order", order.id(), AuditLog.Action.CREATE,
                "Repeat order from " + schedules.size() + " refill schedule(s)");
        return new RepeatOrderResponse(order.id(), order.orderNo(), items.size(), order.status(), linked);
    }

    // ------------------------------------------------------ delivery -> cycle

    /** A delivered order completes the refill cycle for each medicine on it. */
    @EventListener
    @Transactional
    public void onOrderDelivered(OrderDeliveredEvent event) {
        try {
            for (OrderItem item : orderService.items(event.orderId())) {
                scheduleRepository.findByPatientIdAndMedicineId(event.patientId(), item.getMedicineId())
                        .filter(s -> s.getDeletedAt() == null
                                && s.getStatus() == RefillSchedule.Status.ACTIVE)
                        .ifPresent(schedule -> {
                            schedule.setLastDispensedOn(event.deliveredOn());
                            schedule.setNextRefillDate(event.deliveredOn().plusDays(schedule.getCycleDays()));
                            schedule.setLastOrderId(event.orderId());
                            schedule.setTotalCyclesDone(schedule.getTotalCyclesDone() + 1);
                            schedule.setLastTaskCreatedOn(null);
                            scheduleRepository.save(schedule);
                        });
            }
        } catch (RuntimeException ex) {
            // A refill bookkeeping problem must never roll back a delivery.
            log.warn("Could not advance refill schedules for order {}: {}", event.orderId(), ex.getMessage());
        }
    }

    /**
     * Daily job body: a cycle that is a week overdue with nothing dispensed counts as missed.
     * It is recorded as poor adherence and the schedule moves on to the next cycle.
     */
    @Transactional
    public int closeMissedCycles(LocalDate today) {
        int graceDays = settingsService.getInt("refill.grace_days", 7);
        int closed = 0;
        for (RefillSchedule schedule : scheduleRepository.findActiveOverdue(today.minusDays(graceDays))) {
            reminderRepository.findByRefillScheduleIdAndDueDateAndReminderType(schedule.getId(),
                    schedule.getNextRefillDate(), ReminderLog.ReminderType.REFILL_CALL)
                    .filter(r -> r.getStatus() == ReminderLog.Status.PENDING)
                    .ifPresent(r -> {
                        r.setStatus(ReminderLog.Status.FAILED);
                        reminderRepository.save(r);
                    });

            AdherenceLog adherence = new AdherenceLog();
            adherence.setPatientId(schedule.getPatientId());
            adherence.setRefillScheduleId(schedule.getId());
            adherence.setMedicineId(schedule.getMedicineId());
            adherence.setCheckDate(today);
            adherence.setLevel(AdherenceLog.Level.POOR);
            adherence.setNotes("Refill due on " + schedule.getNextRefillDate() + " was not dispensed");
            adherenceRepository.save(adherence);

            schedule.setMissedCycles(schedule.getMissedCycles() + 1);
            schedule.setNextRefillDate(schedule.getNextRefillDate().plusDays(schedule.getCycleDays()));
            schedule.setLastTaskCreatedOn(null);
            scheduleRepository.save(schedule);
            closed++;
        }
        return closed;
    }

    // -------------------------------------------------------------- dashboard

    public RefillDashboard dashboard() {
        LocalDate today = LocalDate.now();
        long dueToday = scheduleRepository.countActiveDueUntil(today);
        long dueWeek = scheduleRepository.countActiveDueUntil(today.plusDays(7));
        long overdue = scheduleRepository.countActiveDueUntil(today.minusDays(1));

        Map<String, Long> outcomes = new LinkedHashMap<>();
        long total = 0;
        long converted = 0;
        for (Object[] row : reminderRepository.countByStatusBetween(today.minusDays(30), today)) {
            long count = ((Number) row[1]).longValue();
            outcomes.put(String.valueOf(row[0]), count);
            total += count;
            if (row[0] == ReminderLog.Status.CONVERTED) {
                converted += count;
            }
        }
        double conversion = total == 0 ? 0 : Math.round(converted * 1000.0 / total) / 10.0;
        long active = scheduleRepository.countByStatusAndDeletedAtIsNull(RefillSchedule.Status.ACTIVE);
        return new RefillDashboard(dueToday, dueWeek, overdue, active, outcomes, conversion);
    }

    // ---------------------------------------------------------------- helpers

    RefillSchedule require(Long id) {
        return scheduleRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Refill schedule", id));
    }

    private void assertAccess(RefillSchedule schedule) {
        dataScopeResolver.assertCanAccessOwner(schedule.getAssignedTo());
    }

    /** Fallback owner for schedules nobody is assigned to; 0 in settings means none. */
    private Long defaultAssignee() {
        int configured = settingsService.getInt("refill.default_assignee", 0);
        return configured > 0 ? (long) configured : null;
    }

    private int validateCycle(Integer cycleDays) {
        int cycle = cycleDays == null ? 30 : cycleDays;
        if (!CYCLES.contains(cycle)) {
            throw new BusinessRuleException("INVALID_CYCLE",
                    "Cycle must be one of 7, 15, 30, 45, 60 or 90 days");
        }
        return cycle;
    }

    @SafeVarargs
    private static <T> T firstNonNull(T... values) {
        for (T value : values) {
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private List<ScheduleResponse> toResponses(List<RefillSchedule> schedules) {
        if (schedules.isEmpty()) {
            return List.of();
        }
        Map<Long, Patient> patients = patientRepository
                .findAllById(schedules.stream().map(RefillSchedule::getPatientId).distinct().toList())
                .stream().collect(Collectors.toMap(Patient::getId, Function.identity()));
        Map<Long, Medicine> medicines = medicineRepository
                .findAllById(schedules.stream().map(RefillSchedule::getMedicineId).distinct().toList())
                .stream().collect(Collectors.toMap(Medicine::getId, Function.identity()));
        Map<Long, String> users = userNames(schedules.stream().map(RefillSchedule::getAssignedTo).toList());

        LocalDate today = LocalDate.now();
        List<ScheduleResponse> result = new ArrayList<>(schedules.size());
        for (RefillSchedule s : schedules) {
            Patient patient = patients.get(s.getPatientId());
            Medicine medicine = medicines.get(s.getMedicineId());
            long daysUntil = ChronoUnit.DAYS.between(today, s.getNextRefillDate());
            result.add(new ScheduleResponse(s.getId(), s.getPatientId(),
                    patient == null ? null : patient.getName(),
                    patient == null ? null : patient.getPhone(), s.getMedicineId(),
                    medicine == null ? null : medicine.getBrandName(), s.getPrescriptionId(),
                    s.getLastOrderId(), s.getCycleDays(), s.getQuantityPerCycle(),
                    s.getLastDispensedOn(), s.getNextRefillDate(), s.reminderDate(),
                    s.getReminderLeadDays(), s.getAssignedTo(), users.get(s.getAssignedTo()),
                    s.getStatus().name(), s.getStopReason(), s.getTotalCyclesDone(),
                    s.getMissedCycles(), daysUntil,
                    s.getStatus() == RefillSchedule.Status.ACTIVE && daysUntil < 0, s.getNotes()));
        }
        return result;
    }

    private List<ReminderResponse> toReminderResponses(List<ReminderLog> logs) {
        if (logs.isEmpty()) {
            return List.of();
        }
        Map<Long, Patient> patients = patientRepository
                .findAllById(logs.stream().map(ReminderLog::getPatientId).distinct().toList())
                .stream().collect(Collectors.toMap(Patient::getId, Function.identity()));
        List<Long> scheduleIds = logs.stream().map(ReminderLog::getRefillScheduleId)
                .filter(java.util.Objects::nonNull).distinct().toList();
        Map<Long, RefillSchedule> schedules = scheduleRepository.findAllById(scheduleIds).stream()
                .collect(Collectors.toMap(RefillSchedule::getId, Function.identity()));
        Map<Long, Medicine> medicines = medicineRepository
                .findAllById(schedules.values().stream().map(RefillSchedule::getMedicineId).distinct().toList())
                .stream().collect(Collectors.toMap(Medicine::getId, Function.identity()));

        List<ReminderResponse> result = new ArrayList<>(logs.size());
        for (ReminderLog r : logs) {
            Patient patient = patients.get(r.getPatientId());
            RefillSchedule schedule = r.getRefillScheduleId() == null ? null
                    : schedules.get(r.getRefillScheduleId());
            Medicine medicine = schedule == null ? null : medicines.get(schedule.getMedicineId());
            result.add(new ReminderResponse(r.getId(), r.getRefillScheduleId(), r.getCampaignId(),
                    r.getPatientId(), patient == null ? null : patient.getName(),
                    patient == null ? null : patient.getPhone(),
                    medicine == null ? null : medicine.getBrandName(), r.getReminderType().name(),
                    r.getDueDate(), r.getTaskId(), r.getAssignedTo(), r.getContactedAt(),
                    r.getOutcome() == null ? null : r.getOutcome().name(), r.getOrderId(),
                    r.getOutcomeNotes(), r.getStatus().name()));
        }
        return result;
    }

    private Map<Long, String> userNames(List<Long> ids) {
        List<Long> distinct = ids.stream().filter(java.util.Objects::nonNull).distinct().toList();
        Map<Long, String> names = new HashMap<>();
        if (!distinct.isEmpty()) {
            for (User user : userRepository.findAllById(distinct)) {
                names.put(user.getId(), user.getName());
            }
        }
        return names;
    }
}
