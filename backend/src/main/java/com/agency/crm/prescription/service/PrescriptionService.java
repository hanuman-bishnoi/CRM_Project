package com.agency.crm.prescription.service;

import com.agency.crm.auth.entity.User;
import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.exception.AccessDeniedDataScopeException;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.notification.NotificationService;
import com.agency.crm.common.security.DataScope;
import com.agency.crm.common.security.DataScopeResolver;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.communication.entity.Notification;
import com.agency.crm.inventory.entity.Medicine;
import com.agency.crm.inventory.service.MedicineService;
import com.agency.crm.inventory.service.StockService;
import com.agency.crm.patient.entity.Patient;
import com.agency.crm.patient.entity.PatientAllergy;
import com.agency.crm.patient.service.PatientService;
import com.agency.crm.prescription.dto.PrescriptionDtos.ItemVerification;
import com.agency.crm.prescription.dto.PrescriptionDtos.PrescriptionItemRequest;
import com.agency.crm.prescription.dto.PrescriptionDtos.PrescriptionItemResponse;
import com.agency.crm.prescription.dto.PrescriptionDtos.PrescriptionRequest;
import com.agency.crm.prescription.dto.PrescriptionDtos.PrescriptionResponse;
import com.agency.crm.prescription.dto.PrescriptionDtos.QueueItem;
import com.agency.crm.prescription.dto.PrescriptionDtos.RxCheckResult;
import com.agency.crm.prescription.dto.PrescriptionDtos.StatusHistoryItem;
import com.agency.crm.prescription.dto.PrescriptionDtos.VerificationContext;
import com.agency.crm.prescription.dto.PrescriptionDtos.VerificationResponse;
import com.agency.crm.prescription.dto.PrescriptionDtos.VerifyRequest;
import com.agency.crm.prescription.entity.Doctor;
import com.agency.crm.prescription.entity.PharmacistVerification;
import com.agency.crm.prescription.entity.Prescription;
import com.agency.crm.prescription.entity.PrescriptionItem;
import com.agency.crm.prescription.entity.PrescriptionStatusHistory;
import com.agency.crm.prescription.repository.DoctorRepository;
import com.agency.crm.prescription.repository.PharmacistVerificationRepository;
import com.agency.crm.prescription.repository.PrescriptionItemRepository;
import com.agency.crm.prescription.repository.PrescriptionRepository;
import com.agency.crm.prescription.repository.PrescriptionStatusHistoryRepository;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.entity.FileUpload;
import com.agency.crm.system.service.AuditService;
import com.agency.crm.system.service.DocumentNumberService;
import com.agency.crm.system.service.FileService;
import com.agency.crm.system.service.SettingsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Prescription upload and pharmacist verification (blueprint module 12).
 *
 * <p>The hard rule this service owns: an order containing a Schedule H / H1
 * medicine is blocked unless an APPROVED, unexpired prescription covers it.
 * That check lives in {@link #checkRxGate}, which the order service calls, so
 * the rule cannot be bypassed from the UI.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class PrescriptionService {

    private static final List<Prescription.Status> QUEUE_STATUSES = List.of(
            Prescription.Status.UPLOADED,
            Prescription.Status.UNDER_REVIEW,
            Prescription.Status.CLARIFICATION_NEEDED);

    private final PrescriptionRepository prescriptionRepository;
    private final PrescriptionItemRepository itemRepository;
    private final PharmacistVerificationRepository verificationRepository;
    private final PrescriptionStatusHistoryRepository historyRepository;
    private final DoctorRepository doctorRepository;
    private final PatientService patientService;
    private final MedicineService medicineService;
    private final StockService stockService;
    private final UserRepository userRepository;
    private final FileService fileService;
    private final DocumentNumberService documentNumberService;
    private final NotificationService notificationService;
    private final SettingsService settingsService;
    private final AuditService auditService;
    private final DataScopeResolver scopes;

    // -------------------------------------------------------------- upload

    @Transactional
    public PrescriptionResponse upload(PrescriptionRequest request, MultipartFile file) {
        Patient patient = patientService.getAccessibleEntity(request.patientId());
        Prescription.Source source = parseSource(request.source());
        if (source == Prescription.Source.E_PRESCRIPTION) {
            assertCanIssueEPrescription(request.doctorId());
        }
        return toResponse(storeUpload(request, file, patient, source));
    }

    void uploadFromPatientLink(Long patientId, MultipartFile file) {
        Patient patient = patientService.getEntity(patientId);
        if (file.isEmpty() || patient.getStatus() != Patient.Status.ACTIVE) {
            throw new BusinessRuleException("PRESCRIPTION_UPLOAD_UNAVAILABLE", "Select a valid prescription file for an active patient");
        }
        var request = new PrescriptionRequest(patientId, null, null, null, null, null, null,
                "UPLOAD", "PATIENT", null, null, null, null, 0, null);
        storeUpload(request, file, patient, Prescription.Source.UPLOAD);
    }

    private Prescription storeUpload(PrescriptionRequest request, MultipartFile file, Patient patient, Prescription.Source source) {
        Long fileId = request.fileId();
        if (file != null && !file.isEmpty()) {
            FileUpload stored = fileService.upload(file, FileUpload.Category.PRESCRIPTION,
                    "PATIENT", patient.getId());
            fileId = stored.getId();
        } else if (fileId != null) {
            requirePatientFile(fileId, patient.getId());
        }
        if (fileId == null && request.items() == null) {
            throw new BusinessRuleException("PRESCRIPTION_EMPTY",
                    "Attach the prescription image or PDF, or enter the medicines");
        }

        Prescription prescription = new Prescription();
        prescription.setPrescriptionNo(documentNumberService.next("RX", "RX"));
        prescription.setPatientId(patient.getId());
        prescription.setFamilyMemberId(request.familyMemberId());
        prescription.setDoctorId(request.doctorId());
        prescription.setDoctorNameRaw(request.doctorNameRaw());
        prescription.setDoctorRegNoRaw(request.doctorRegNoRaw());
        prescription.setClinicNameRaw(request.clinicNameRaw());
        prescription.setFileId(fileId);
        prescription.setSource(source);
        prescription.setUploadChannel(parseChannel(request.uploadChannel()));
        prescription.setUploadedBy(SecurityUtils.currentUserId());
        prescription.setIssuedOn(request.issuedOn());
        prescription.setValidTill(request.validTill() != null ? request.validTill()
                : defaultValidTill(request.issuedOn()));
        prescription.setDiagnosis(request.diagnosis());
        prescription.setNotes(request.notes());
        prescription.setRefillsAllowed(request.refillsAllowed());
        prescription.setStatus(Prescription.Status.UPLOADED);

        Prescription saved = prescriptionRepository.save(prescription);

        if (request.items() != null && !request.items().isEmpty()) {
            saveItems(saved, request.items());
            applyScheduleFlags(saved);
            prescriptionRepository.save(saved);
        }

        historyRepository.save(PrescriptionStatusHistory.of(saved.getId(), null,
                Prescription.Status.UPLOADED.name(), SecurityUtils.currentUserId(),
                "Uploaded via " + saved.getUploadChannel()));

        notifyPharmacists(saved, patient);
        auditService.recordSensitive("Prescription", saved.getId(), AuditLog.Action.CREATE,
                "Uploaded prescription " + saved.getPrescriptionNo()
                        + " for patient " + patient.getPatientCode());
        return saved;
    }

    private void assertCanIssueEPrescription(Long doctorId) {
        Doctor doctor = doctorId == null ? null : doctorRepository.findByIdAndDeletedAtIsNull(doctorId).orElse(null);
        if (doctor == null || !SecurityUtils.requireUserId().equals(doctor.getUserId())) {
            throw new AccessDeniedDataScopeException();
        }
        if (!doctor.isVerified() || !doctor.isCanEPrescribe()) {
            throw new BusinessRuleException("E_PRESCRIPTION_NOT_ALLOWED",
                    "Only a verified doctor with e-prescribe rights can issue an e-prescription");
        }
    }

    @Transactional
    public FileService.FileContent downloadFile(Long id) {
        Prescription prescription = requireAccessiblePrescription(id);
        Long fileId = prescription.getFileId();
        if (fileId == null) {
            throw new NotFoundException("This prescription has no attached file");
        }
        requirePatientFile(fileId, prescription.getPatientId());
        var file = fileService.download(fileId);
        auditService.recordSensitive("Prescription", id, AuditLog.Action.DOWNLOAD,
                "Downloaded attachment for prescription " + prescription.getPrescriptionNo());
        return file;
    }

    private void requirePatientFile(Long fileId, Long patientId) {
        FileUpload attachment = fileService.getMetadata(fileId);
        if (attachment.getCategory() != FileUpload.Category.PRESCRIPTION
                || !"PATIENT".equals(attachment.getRefType()) || !patientId.equals(attachment.getRefId())) {
            throw new NotFoundException("Prescription file", fileId);
        }
    }

    @Transactional
    public PrescriptionResponse updateItems(Long id, List<PrescriptionItemRequest> items) {
        Prescription prescription = requireAccessiblePrescription(id);
        if (prescription.getStatus() == Prescription.Status.APPROVED) {
            throw new BusinessRuleException("PRESCRIPTION_APPROVED",
                    "An approved prescription cannot be edited. Upload a new one.");
        }
        itemRepository.deleteByPrescriptionId(id);
        saveItems(prescription, items);
        applyScheduleFlags(prescription);
        return toResponse(prescriptionRepository.save(prescription));
    }

    private void saveItems(Prescription prescription, List<PrescriptionItemRequest> requests) {
        int order = 1;
        List<PrescriptionItem> items = new ArrayList<>();
        for (PrescriptionItemRequest request : requests) {
            PrescriptionItem item = new PrescriptionItem();
            item.setPrescriptionId(prescription.getId());
            item.setMedicineId(request.medicineId());
            item.setMedicineNameRaw(request.medicineNameRaw().trim());
            item.setStrength(request.strength());
            item.setForm(request.form());
            item.setDosage(request.dosage());
            item.setFrequency(request.frequency());
            item.setDurationDays(request.durationDays());
            item.setQuantity(request.quantity());
            item.setInstructions(request.instructions());
            item.setSubstitutable(request.substitutable());
            item.setSortOrder(order++);
            items.add(item);
        }
        itemRepository.saveAll(items);
    }

    /** Sets the Schedule H / H1 flags from the mapped medicines. */
    private void applyScheduleFlags(Prescription prescription) {
        List<Long> medicineIds = itemRepository.findMedicineIds(prescription.getId());
        boolean scheduleH = false;
        boolean scheduleH1 = false;

        for (Long medicineId : medicineIds) {
            Medicine medicine = medicineService.getEntity(medicineId);
            if (medicine.getScheduleType() == Medicine.ScheduleType.SCHEDULE_H) {
                scheduleH = true;
            }
            if (medicine.getScheduleType() == Medicine.ScheduleType.SCHEDULE_H1
                    || medicine.getScheduleType() == Medicine.ScheduleType.SCHEDULE_X
                    || medicine.getScheduleType() == Medicine.ScheduleType.NARCOTIC) {
                scheduleH1 = true;
            }
        }
        prescription.setScheduleH(scheduleH);
        prescription.setScheduleH1(scheduleH1);
    }

    // -------------------------------------------------------- verification

    /** Everything the pharmacist needs before deciding, including allergy warnings. */
    public VerificationContext verificationContext(Long id) {
        Prescription prescription = requireAccessiblePrescription(id);
        auditService.recordSensitive("Prescription", id, AuditLog.Action.VIEW_SENSITIVE,
                "Opened prescription " + prescription.getPrescriptionNo() + " for verification");

        List<String> allergyWarnings = new ArrayList<>();
        List<String> scheduleWarnings = new ArrayList<>();
        List<String> stockWarnings = new ArrayList<>();

        for (PrescriptionItem item : items(id)) {
            if (item.getMedicineId() == null) {
                scheduleWarnings.add(item.getMedicineNameRaw()
                        + ": not mapped to a catalog medicine yet");
                continue;
            }
            Medicine medicine = medicineService.getEntity(item.getMedicineId());

            if (medicine.needsRegisterEntry()) {
                scheduleWarnings.add("%s is %s: a register entry is required on dispensing"
                        .formatted(medicine.getBrandName(), medicine.getScheduleType()));
            }
            List<Long> saltIds = medicineService.saltIdsOf(medicine.getId());
            for (PatientAllergy allergy : patientService.activeDrugAllergies(
                    prescription.getPatientId(), saltIds)) {
                allergyWarnings.add("%s may conflict with a recorded %s allergy (%s)"
                        .formatted(medicine.getBrandName(), allergy.getSeverity(),
                                allergy.getAllergen()));
            }
            int available = stockService.availableQuantity(medicine.getId());
            if (available == 0) {
                stockWarnings.add(medicine.getBrandName() + " is out of stock");
            }
        }

        return new VerificationContext(toResponse(prescription), allergyWarnings, scheduleWarnings,
                stockWarnings, history(id), verifications(id));
    }

    @Transactional
    public PrescriptionResponse claimForReview(Long id) {
        Prescription prescription = requireAccessiblePrescription(id);
        if (prescription.getStatus() == Prescription.Status.UPLOADED) {
            changeStatus(prescription, Prescription.Status.UNDER_REVIEW, "Picked up for review");
            prescriptionRepository.save(prescription);
        }
        return toResponse(prescription);
    }

    /**
     * Records the pharmacist's decision. Approving requires the pharmacist to
     * have verified every line, so nothing is approved unseen.
     */
    @Transactional
    public PrescriptionResponse verify(Long id, VerifyRequest request) {
        SecurityUtils.requirePermission("PRESCRIPTION_VERIFY");

        Prescription prescription = requireAccessiblePrescription(id);
        if (prescription.getStatus() == Prescription.Status.APPROVED) {
            throw new BusinessRuleException("ALREADY_APPROVED", "This prescription is already approved");
        }
        if (prescription.getStatus() == Prescription.Status.EXPIRED) {
            throw new BusinessRuleException("PRESCRIPTION_EXPIRED",
                    "This prescription has expired. Ask the patient for a current one.");
        }

        PharmacistVerification.Decision decision = parseDecision(request.decision());
        List<PrescriptionItem> items = items(id);

        if (decision != PharmacistVerification.Decision.APPROVED
                && (request.reason() == null || request.reason().isBlank())) {
            throw new BusinessRuleException("REASON_REQUIRED",
                    "A reason is required to reject or ask for clarification");
        }
        if (decision == PharmacistVerification.Decision.APPROVED && items.isEmpty()) {
            throw new BusinessRuleException("NO_ITEMS",
                    "Enter the prescribed medicines before approving");
        }

        applyItemVerifications(items, request.itemVerifications());

        if (decision == PharmacistVerification.Decision.APPROVED) {
            List<String> unverified = items.stream()
                    .filter(item -> !item.isVerified())
                    .map(PrescriptionItem::getMedicineNameRaw)
                    .toList();
            if (!unverified.isEmpty()) {
                throw new BusinessRuleException("ITEMS_NOT_VERIFIED",
                        "Verify every line before approving. Pending: " + String.join(", ", unverified));
            }
        }

        boolean allergyConflict = detectAllergyConflict(prescription, items);

        User pharmacist = userRepository.findByIdAndDeletedAtIsNull(SecurityUtils.requireUserId())
                .orElseThrow(() -> new NotFoundException("User", SecurityUtils.requireUserId()));

        PharmacistVerification verification = new PharmacistVerification();
        verification.setPrescriptionId(id);
        verification.setPharmacistId(pharmacist.getId());
        verification.setPharmacistRegNo(pharmacist.getEmployeeCode());
        verification.setDecision(decision);
        verification.setReason(request.reason());
        verification.setCheckedItems(items.size());
        verification.setFlaggedInteractions(request.flaggedInteractions());
        verification.setAllergyConflictFound(allergyConflict);
        verification.setTimeTakenSeconds(request.timeTakenSeconds());
        verificationRepository.save(verification);

        switch (decision) {
            case APPROVED -> {
                prescription.setVerifiedBy(pharmacist.getId());
                prescription.setVerifiedAt(Instant.now());
                prescription.setRejectionReason(null);
                if (request.validTill() != null) {
                    prescription.setValidTill(request.validTill());
                }
                if (request.refillsAllowed() != null) {
                    prescription.setRefillsAllowed(request.refillsAllowed());
                }
                applyScheduleFlags(prescription);
                changeStatus(prescription, Prescription.Status.APPROVED, request.reason());
            }
            case REJECTED -> {
                prescription.setRejectionReason(request.reason());
                prescription.setVerifiedBy(pharmacist.getId());
                prescription.setVerifiedAt(Instant.now());
                changeStatus(prescription, Prescription.Status.REJECTED, request.reason());
            }
            case CLARIFICATION_REQUESTED ->
                    changeStatus(prescription, Prescription.Status.CLARIFICATION_NEEDED,
                            request.reason());
        }

        Prescription saved = prescriptionRepository.save(prescription);
        notifyUploader(saved, decision, request.reason());

        auditService.recordSensitive("Prescription", id, decision
                        == PharmacistVerification.Decision.APPROVED
                        ? AuditLog.Action.APPROVE : AuditLog.Action.REJECT,
                "%s by %s%s".formatted(decision, pharmacist.getName(),
                        request.reason() == null ? "" : ": " + request.reason()));
        return toResponse(saved);
    }

    private void applyItemVerifications(List<PrescriptionItem> items,
                                        List<ItemVerification> verifications) {
        if (verifications == null || verifications.isEmpty()) {
            return;
        }
        for (ItemVerification verification : verifications) {
            items.stream()
                    .filter(item -> item.getId().equals(verification.itemId()))
                    .findFirst()
                    .ifPresent(item -> {
                        if (verification.medicineId() != null) {
                            // Pharmacist maps the handwritten name to a catalog medicine.
                            medicineService.getEntity(verification.medicineId());
                            item.setMedicineId(verification.medicineId());
                        }
                        item.setVerified(verification.verified());
                        item.setVerificationNote(verification.note());
                        itemRepository.save(item);
                    });
        }
    }

    private boolean detectAllergyConflict(Prescription prescription, List<PrescriptionItem> items) {
        for (PrescriptionItem item : items) {
            if (item.getMedicineId() == null) {
                continue;
            }
            List<Long> saltIds = medicineService.saltIdsOf(item.getMedicineId());
            if (!patientService.activeDrugAllergies(prescription.getPatientId(), saltIds).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------- Rx gate

    /**
     * The order-time gate. Returns {@code allowed = false} when any medicine in
     * the basket needs a prescription and no approved, valid one covers it.
     *
     * <p>Called by the order service, so the rule holds regardless of the UI
     * (blueprint 7.8: "backend rule, sirf UI nahi").
     */
    public RxCheckResult checkRxGate(Long patientId, Long prescriptionId, List<Long> medicineIds) {
        patientService.getAccessibleEntity(patientId);
        boolean enforce = settingsService.getBoolean("rx.block_schedule_h_without_approval", true);

        List<String> needsRx = new ArrayList<>();
        for (Long medicineId : medicineIds) {
            Medicine medicine = medicineService.getEntity(medicineId);
            if (medicine.requiresPrescription()) {
                needsRx.add(medicine.getBrandName());
            }
        }
        if (needsRx.isEmpty()) {
            return new RxCheckResult(true, null, prescriptionId, List.of());
        }
        if (!enforce) {
            log.warn("Rx enforcement is switched off; allowing {} without a prescription", needsRx);
            return new RxCheckResult(true, "Rx enforcement disabled in settings",
                    prescriptionId, List.of());
        }

        Optional<Prescription> covering = prescriptionId != null
                ? prescriptionRepository.findByIdAndDeletedAtIsNull(prescriptionId)
                        .filter(Prescription::isValidNow)
                        .filter(prescription -> prescription.getPatientId().equals(patientId))
                : prescriptionRepository.findValidApproved(patientId).stream().findFirst();

        if (covering.isEmpty()) {
            return new RxCheckResult(false,
                    "These medicines need a verified prescription: " + String.join(", ", needsRx),
                    null, needsRx);
        }

        Prescription prescription = covering.get();
        List<Long> prescribed = itemRepository.findMedicineIds(prescription.getId());
        List<String> notCovered = new ArrayList<>();
        for (Long medicineId : medicineIds) {
            Medicine medicine = medicineService.getEntity(medicineId);
            if (medicine.requiresPrescription() && !prescribed.contains(medicineId)) {
                notCovered.add(medicine.getBrandName());
            }
        }
        if (!notCovered.isEmpty()) {
            return new RxCheckResult(false,
                    "Prescription " + prescription.getPrescriptionNo()
                            + " does not cover: " + String.join(", ", notCovered),
                    prescription.getId(), notCovered);
        }
        return new RxCheckResult(true, null, prescription.getId(), List.of());
    }

    /** Consumes one refill when a repeat order is placed against a prescription. */
    @Transactional
    public void consumeRefill(Long prescriptionId) {
        Prescription prescription = requirePrescription(prescriptionId);
        if (!prescription.hasRefillLeft()) {
            throw new BusinessRuleException("NO_REFILL_LEFT",
                    "Prescription " + prescription.getPrescriptionNo() + " has no refills left");
        }
        prescription.setRefillsUsed(prescription.getRefillsUsed() + 1);
        prescriptionRepository.save(prescription);
    }

    // ------------------------------------------------------------- queries

    public Page<QueueItem> queue(Pageable pageable) {
        return scopedStatus(QUEUE_STATUSES, pageable).map(this::toQueueItem);
    }

    @Transactional
    public Page<PrescriptionResponse> forPatient(Long patientId, Pageable pageable) {
        auditPatientRead(patientId);
        return prescriptionRepository
                .findByPatientIdAndDeletedAtIsNullOrderByCreatedAtDesc(patientId, pageable)
                .map(this::toResponse);
    }

    @Transactional
    public Page<PrescriptionResponse> byStatus(Prescription.Status status, Pageable pageable) {
        return scopedStatus(List.of(status), pageable).map(row -> {
            auditService.recordSensitive("Prescription", row.getId(), AuditLog.Action.VIEW_SENSITIVE, "Viewed prescription in status list");
            return toResponse(row);
        });
    }

    public PrescriptionResponse get(Long id) {
        Prescription prescription = requireAccessiblePrescription(id);
        auditService.recordSensitive("Prescription", id, AuditLog.Action.VIEW_SENSITIVE,
                "Viewed prescription " + prescription.getPrescriptionNo());
        return toResponse(prescription);
    }

    @Transactional
    public List<PrescriptionResponse> validFor(Long patientId) {
        auditPatientRead(patientId);
        return prescriptionRepository.findValidApproved(patientId).stream()
                .map(this::toResponse)
                .toList();
    }

    public long pendingCount() {
        return scopedStatus(QUEUE_STATUSES, PageRequest.of(0, 1)).getTotalElements();
    }

    private Page<Prescription> scopedStatus(List<Prescription.Status> statuses, Pageable pageable) {
        var caller = SecurityUtils.requireUser();
        return scopes.visibleUserIds(caller)
                .map(owners -> prescriptionRepository.findScopedByStatus(caller.getTenantId(),
                        statuses.stream().map(Enum::name).toList(), owners, caller.getDataScope() != DataScope.OWN,
                        "DOCTOR".equals(caller.getRoleCode()), caller.getId(),
                        PageRequest.of(pageable.getPageNumber(), pageable.getPageSize())))
                .orElseGet(() -> prescriptionRepository.findQueue(statuses, pageable));
    }

    @Transactional
    public List<StatusHistoryItem> history(Long prescriptionId) {
        auditPrescriptionRead(prescriptionId, "Viewed prescription status history");
        return historyRepository
                .findByPrescriptionIdAndDeletedAtIsNullOrderByChangedAtDesc(prescriptionId).stream()
                .map(entry -> new StatusHistoryItem(entry.getId(), entry.getFromStatus(),
                        entry.getToStatus(), entry.getChangedBy(), userName(entry.getChangedBy()),
                        entry.getChangedAt(), entry.getNote()))
                .toList();
    }

    @Transactional
    public List<VerificationResponse> verifications(Long prescriptionId) {
        auditPrescriptionRead(prescriptionId, "Viewed prescription verification history");
        return verificationRepository
                .findByPrescriptionIdAndDeletedAtIsNullOrderByDecidedAtDesc(prescriptionId).stream()
                .map(verification -> new VerificationResponse(verification.getId(),
                        verification.getPrescriptionId(), verification.getPharmacistId(),
                        userName(verification.getPharmacistId()), verification.getPharmacistRegNo(),
                        verification.getDecision().name(), verification.getReason(),
                        verification.getCheckedItems(), verification.getFlaggedInteractions(),
                        verification.isAllergyConflictFound(), verification.getDecidedAt()))
                .toList();
    }

    /** Nightly job: approved prescriptions past their validity become EXPIRED. */
    @Transactional
    public int expireLapsed(LocalDate asOf) {
        List<Prescription> lapsed = prescriptionRepository.findNewlyExpired(asOf);
        lapsed.forEach(prescription -> {
            changeStatus(prescription, Prescription.Status.EXPIRED,
                    "Validity ended on " + prescription.getValidTill());
            prescriptionRepository.save(prescription);
        });
        if (!lapsed.isEmpty()) {
            log.info("Marked {} prescription(s) expired as of {}", lapsed.size(), asOf);
        }
        return lapsed.size();
    }

    // ------------------------------------------------------------- helpers

    private void changeStatus(Prescription prescription, Prescription.Status target, String note) {
        String from = prescription.getStatus().name();
        prescription.setStatus(target);
        historyRepository.save(PrescriptionStatusHistory.of(prescription.getId(), from,
                target.name(), SecurityUtils.currentUserId(), note));
    }

    private void notifyPharmacists(Prescription prescription, Patient patient) {
        userRepository.findActiveByRoleCodes(List.of("PHARMACIST", "ADMIN")).forEach(user ->
                notificationService.notify(user.getId(), Notification.Type.RX_PENDING,
                        "Prescription to verify: " + patient.getName(),
                        prescription.getPrescriptionNo()
                                + (prescription.isScheduleH1() ? " (Schedule H1)" : ""),
                        "PRESCRIPTION", prescription.getId(),
                        "/prescriptions/" + prescription.getId(),
                        prescription.isScheduleH1()
                                ? Notification.Severity.WARNING : Notification.Severity.INFO));
    }

    private void notifyUploader(Prescription prescription,
                                PharmacistVerification.Decision decision, String reason) {
        if (prescription.getUploadedBy() == null) {
            return;
        }
        Notification.Type type = switch (decision) {
            case APPROVED -> Notification.Type.RX_APPROVED;
            case REJECTED -> Notification.Type.RX_REJECTED;
            case CLARIFICATION_REQUESTED -> Notification.Type.RX_PENDING;
        };
        notificationService.notify(prescription.getUploadedBy(), type,
                "Prescription " + prescription.getPrescriptionNo() + ": "
                        + decision.name().toLowerCase().replace('_', ' '),
                reason, "PRESCRIPTION", prescription.getId(),
                "/prescriptions/" + prescription.getId(),
                decision == PharmacistVerification.Decision.APPROVED
                        ? Notification.Severity.SUCCESS : Notification.Severity.WARNING);
    }

    private LocalDate defaultValidTill(LocalDate issuedOn) {
        int days = settingsService.getInt("rx.validity_days", 30);
        LocalDate base = issuedOn == null ? LocalDate.now() : issuedOn;
        return base.plusDays(days);
    }

    private List<PrescriptionItem> items(Long prescriptionId) {
        return itemRepository
                .findByPrescriptionIdAndDeletedAtIsNullOrderBySortOrderAsc(prescriptionId);
    }

    public Prescription requirePrescription(Long id) {
        return prescriptionRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Prescription", id));
    }

    private Prescription requireAccessiblePrescription(Long id) {
        Prescription prescription = requirePrescription(id);
        patientService.getAccessibleEntity(prescription.getPatientId());
        return prescription;
    }

    private void auditPatientRead(Long patientId) {
        patientService.getAccessibleEntity(patientId);
        auditService.recordSensitive("Patient", patientId, AuditLog.Action.VIEW_SENSITIVE, "Viewed patient prescriptions");
    }

    private void auditPrescriptionRead(Long id, String message) {
        requireAccessiblePrescription(id);
        auditService.recordSensitive("Prescription", id, AuditLog.Action.VIEW_SENSITIVE, message);
    }

    private QueueItem toQueueItem(Prescription prescription) {
        Patient patient = patientService.getEntity(prescription.getPatientId());
        long waiting = Duration.between(prescription.getCreatedAt(), Instant.now()).toMinutes();
        return new QueueItem(prescription.getId(), prescription.getPrescriptionNo(),
                patient.getId(), patient.getName(), patient.getPhone(),
                prescription.getStatus().name(),
                (int) itemRepository.countByPrescriptionIdAndDeletedAtIsNull(prescription.getId()),
                prescription.isScheduleH1(), prescription.getCreatedAt(), waiting,
                prescription.getUploadChannel().name());
    }

    public PrescriptionResponse toResponse(Prescription prescription) {
        Patient patient = patientService.getEntity(prescription.getPatientId());
        Doctor doctor = prescription.getDoctorId() == null ? null
                : doctorRepository.findByIdAndDeletedAtIsNull(prescription.getDoctorId()).orElse(null);

        List<PrescriptionItemResponse> items = items(prescription.getId()).stream()
                .map(this::toItemResponse)
                .toList();

        return new PrescriptionResponse(prescription.getId(), prescription.getPrescriptionNo(),
                patient.getId(), patient.getName(), patient.getPhone(),
                prescription.getFamilyMemberId(), prescription.getDoctorId(),
                doctor != null ? doctor.getName() : prescription.getDoctorNameRaw(),
                doctor != null ? doctor.getRegistrationNo() : prescription.getDoctorRegNoRaw(),
                doctor != null ? doctor.getClinicName() : prescription.getClinicNameRaw(),
                prescription.getFileId(), prescription.getSource().name(),
                prescription.getUploadChannel().name(), prescription.getIssuedOn(),
                prescription.getValidTill(), prescription.getDiagnosis(), prescription.getNotes(),
                prescription.getStatus().name(), prescription.getVerifiedBy(),
                userName(prescription.getVerifiedBy()), prescription.getVerifiedAt(),
                prescription.getRejectionReason(), prescription.isScheduleH(),
                prescription.isScheduleH1(), prescription.getRefillsAllowed(),
                prescription.getRefillsUsed(), prescription.isValidNow(), items,
                prescription.getCreatedAt());
    }

    private PrescriptionItemResponse toItemResponse(PrescriptionItem item) {
        Medicine medicine = item.getMedicineId() == null ? null
                : medicineService.getEntity(item.getMedicineId());
        return new PrescriptionItemResponse(item.getId(), item.getMedicineId(),
                medicine == null ? null : medicine.getBrandName(), item.getMedicineNameRaw(),
                item.getStrength(), item.getForm(), item.getDosage(), item.getFrequency(),
                item.getDurationDays(), item.getQuantity(), item.getInstructions(),
                item.isSubstitutable(), item.isVerified(), item.getVerificationNote(),
                medicine == null ? null : medicine.getScheduleType().name(),
                medicine != null && medicine.requiresPrescription(),
                medicine == null ? 0 : stockService.availableQuantity(medicine.getId()));
    }

    private String userName(Long userId) {
        return userId == null ? null
                : userRepository.findByIdAndDeletedAtIsNull(userId).map(User::getName).orElse(null);
    }

    private Prescription.Source parseSource(String raw) {
        if (raw == null || raw.isBlank()) {
            return Prescription.Source.UPLOAD;
        }
        try {
            return Prescription.Source.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleException("INVALID_SOURCE", "Source must be UPLOAD or E_PRESCRIPTION");
        }
    }

    private Prescription.UploadChannel parseChannel(String raw) {
        if (raw == null || raw.isBlank()) {
            return Prescription.UploadChannel.TELECALLER;
        }
        try {
            return Prescription.UploadChannel.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return Prescription.UploadChannel.TELECALLER;
        }
    }

    private PharmacistVerification.Decision parseDecision(String raw) {
        try {
            return PharmacistVerification.Decision.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new BusinessRuleException("INVALID_DECISION",
                    "Decision must be APPROVED, REJECTED or CLARIFICATION_REQUESTED");
        }
    }
}
