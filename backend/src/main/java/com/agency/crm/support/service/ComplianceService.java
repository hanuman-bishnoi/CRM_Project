package com.agency.crm.support.service;

import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.DuplicateException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.notification.NotificationService;
import com.agency.crm.common.security.DataScopeResolver;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.communication.entity.Notification;
import com.agency.crm.inventory.entity.MedicineBatch;
import com.agency.crm.inventory.repository.MedicineBatchRepository;
import com.agency.crm.inventory.repository.MedicineRepository;
import com.agency.crm.inventory.repository.WarehouseRepository;
import com.agency.crm.order.entity.Order;
import com.agency.crm.order.repository.OrderRepository;
import com.agency.crm.organization.repository.BranchRepository;
import com.agency.crm.patient.service.PatientService;
import com.agency.crm.support.dto.ComplianceDtos.*;
import com.agency.crm.support.entity.AdverseEventReport;
import com.agency.crm.support.entity.DrugLicense;
import com.agency.crm.support.repository.AdverseEventReportRepository;
import com.agency.crm.support.repository.DrugLicenseRepository;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import com.agency.crm.system.service.DocumentNumberService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceService {
    private final AdverseEventReportRepository events;
    private final DrugLicenseRepository licenses;
    private final OrderRepository orders;
    private final PatientService patients;
    private final MedicineRepository medicines;
    private final MedicineBatchRepository batches;
    private final WarehouseRepository warehouses;
    private final BranchRepository branches;
    private final UserRepository users;
    private final DataScopeResolver scopes;
    private final DocumentNumberService numbers;
    private final AuditService audit;
    private final NotificationService notifications;

    public Page<AdverseEventReport> events(AdverseEventReport.Status status, Pageable page) {
        Specification<AdverseEventReport> filter = (root, query, cb) -> cb.isNull(root.get("deletedAt"));
        if (status != null) {
            filter = filter.and((root, query, cb) -> cb.equal(root.get("status"), status));
        }
        var visible = scopes.visibleUserIds();
        if (visible.isPresent()) {
            filter = filter.and((root, query, cb) -> root.get("createdBy").in(visible.get()));
        }
        Page<AdverseEventReport> result = events.findAll(filter, page);
        audit.recordSensitive("AdverseEvent", null, AuditLog.Action.VIEW_SENSITIVE, "Listed adverse event reports");
        return result;
    }

    public AdverseEventReport event(Long id) {
        AdverseEventReport event = requireEvent(id);
        audit.recordSensitive("AdverseEvent", id, AuditLog.Action.VIEW_SENSITIVE, "Viewed adverse event report");
        return event;
    }

    @Transactional
    public AdverseEventReport createEvent(AdverseEventRequest request) {
        Long patientId = request.patientId();
        if (request.orderId() != null) {
            Order order = orders.findByIdAndDeletedAtIsNull(request.orderId())
                    .orElseThrow(() -> new NotFoundException("Order", request.orderId()));
            if (patientId != null && !patientId.equals(order.getPatientId())) {
                throw new BusinessRuleException("EVENT_LINK_MISMATCH", "Order belongs to a different patient");
            }
            patientId = order.getPatientId();
        }
        if (patientId != null) {
            scopes.assertCanAccessOwner(patients.getEntity(patientId).getAssignedTo());
        }
        Long medicineId = request.medicineId();
        if (request.batchId() != null) {
            MedicineBatch batch = batches.findByIdAndDeletedAtIsNull(request.batchId())
                    .orElseThrow(() -> new NotFoundException("Medicine batch", request.batchId()));
            if (medicineId != null && !medicineId.equals(batch.getMedicineId())) {
                throw new BusinessRuleException("EVENT_LINK_MISMATCH", "Batch belongs to a different medicine");
            }
            medicineId = batch.getMedicineId();
        }
        if (medicineId != null && medicines.findByIdAndDeletedAtIsNull(medicineId).isEmpty()) {
            throw new NotFoundException("Medicine", medicineId);
        }
        AdverseEventReport event = new AdverseEventReport();
        event.setReportNo(numbers.next("ADVERSE_EVENT", "AER"));
        event.setPatientId(patientId);
        event.setOrderId(request.orderId());
        event.setMedicineId(medicineId);
        event.setBatchId(request.batchId());
        event.setEventDate(request.eventDate());
        event.setReactionDescription(request.reactionDescription());
        event.setSeverity(request.severity());
        event.setOutcome(request.outcome());
        event.setHospitalizationRequired(request.hospitalizationRequired());
        event.setConcomitantMedicines(request.concomitantMedicines());
        if (request.reporterType() != null) {
            event.setReporterType(request.reporterType());
        }
        event.setReporterName(request.reporterName());
        event.setReporterContact(request.reporterContact());
        events.save(event);
        audit.recordSensitive("AdverseEvent", event.getId(), AuditLog.Action.CREATE, "Recorded adverse event");
        return event;
    }

    @Transactional
    public AdverseEventReport review(Long id, AdverseEventReview request) {
        AdverseEventReport event = requireEvent(id);
        if (event.getStatus() == AdverseEventReport.Status.CLOSED
                || request.status() == AdverseEventReport.Status.REPORTED) {
            throw new BusinessRuleException("INVALID_EVENT_STATUS", "Closed reports cannot be reviewed or set to reported");
        }
        if (request.reportedToAuthorityOn() != null
                && (request.authorityName() == null || request.authorityName().isBlank())) {
            throw new BusinessRuleException("AUTHORITY_REQUIRED", "Enter the reporting authority");
        }
        if (request.outcome() != null) {
            event.setOutcome(request.outcome());
        }
        if (request.actionTaken() != null) {
            event.setActionTaken(request.actionTaken());
        }
        if (request.reportedToAuthorityOn() != null) {
            event.setReportedToAuthority(true);
            event.setAuthorityName(request.authorityName());
            event.setAuthorityRefNo(request.authorityReference());
            event.setReportedToAuthorityOn(request.reportedToAuthorityOn());
        }
        event.setStatus(request.status());
        event.setReviewedAt(Instant.now());
        event.setReviewedBy(SecurityUtils.requireUserId());
        audit.recordSensitive("AdverseEvent", id, AuditLog.Action.UPDATE, "Reviewed adverse event");
        return event;
    }

    public Page<DrugLicense> licenses(DrugLicense.Status status, Pageable page) {
        Specification<DrugLicense> filter = (root, query, cb) -> cb.isNull(root.get("deletedAt"));
        if (status != null) {
            filter = filter.and((root, query, cb) -> cb.equal(root.get("status"), status));
        }
        Long branch = scopes.restrictedBranchId();
        if (branch != null) {
            filter = filter.and((root, query, cb) -> cb.equal(root.get("branchId"), branch));
        }
        return licenses.findAll(filter, page);
    }

    public DrugLicense license(Long id) {
        DrugLicense license = licenses.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Licence", id));
        assertBranch(license.getBranchId());
        return license;
    }

    @Transactional
    public DrugLicense saveLicense(Long id, LicenseRequest request) {
        DrugLicense entry = id == null ? new DrugLicense() : license(id);
        assertBranch(request.branchId());
        if (request.validFrom() != null && request.validFrom().isAfter(request.validTill())
                || request.issuedOn() != null && request.issuedOn().isAfter(request.validTill())) {
            throw new BusinessRuleException("INVALID_LICENSE_DATES", "Licence expiry precedes its issue or start date");
        }
        if (request.branchId() != null && branches.findByIdAndDeletedAtIsNull(request.branchId()).isEmpty()) {
            throw new NotFoundException("Branch", request.branchId());
        }
        if (request.warehouseId() != null) {
            var warehouse = warehouses.findByIdAndDeletedAtIsNull(request.warehouseId())
                    .orElseThrow(() -> new NotFoundException("Warehouse", request.warehouseId()));
            if (request.branchId() != null && !request.branchId().equals(warehouse.getBranchId())) {
                throw new BusinessRuleException("LICENSE_BRANCH_MISMATCH", "Warehouse belongs to a different branch");
            }
        }
        if (request.pharmacistUserId() != null && users.findByIdAndDeletedAtIsNull(request.pharmacistUserId()).isEmpty()) {
            throw new NotFoundException("Pharmacist user", request.pharmacistUserId());
        }
        String number = request.licenseNo().strip();
        if (licenses.existsByLicenseTypeAndLicenseNoAndIdNot(request.licenseType(), number, id == null ? 0L : id)) {
            throw new DuplicateException("Licence number already exists");
        }
        if (!request.validTill().equals(entry.getValidTill())) {
            entry.setLastAlertSentOn(null);
        }
        entry.setLicenseType(request.licenseType());
        entry.setLicenseNo(number);
        entry.setHolderName(request.holderName().strip());
        entry.setIssuingAuthority(request.issuingAuthority());
        entry.setBranchId(request.branchId());
        entry.setWarehouseId(request.warehouseId());
        entry.setPharmacistUserId(request.pharmacistUserId());
        entry.setPharmacistRegNo(request.pharmacistRegNo());
        entry.setPremisesAddress(request.premisesAddress());
        entry.setIssuedOn(request.issuedOn());
        entry.setValidFrom(request.validFrom());
        entry.setValidTill(request.validTill());
        entry.setRenewalAppliedOn(request.renewalAppliedOn());
        if (request.status() != null) {
            entry.setStatus(request.status());
        }
        if (request.alertDaysBefore() != null) {
            entry.setAlertDaysBefore(request.alertDaysBefore());
        }
        entry.setNotes(request.notes());
        licenses.save(entry);
        audit.record("DrugLicense", entry.getId(), id == null ? AuditLog.Action.CREATE : AuditLog.Action.UPDATE,
                "Saved licence or registration");
        return entry;
    }

    @Transactional
    public int checkLicenses(LocalDate date) {
        int sent = 0;
        var admins = users.findActiveByRoleCodes(List.of("ADMIN"));
        for (DrugLicense entry : licenses.findByStatusInAndDeletedAtIsNull(List.of(
                DrugLicense.Status.ACTIVE, DrugLicense.Status.EXPIRING_SOON,
                DrugLicense.Status.EXPIRED, DrugLicense.Status.RENEWAL_PENDING))) {
            DrugLicense.Status prior = entry.getStatus();
            if (entry.getValidTill().isBefore(date)) {
                entry.setStatus(DrugLicense.Status.EXPIRED);
            } else if (prior != DrugLicense.Status.RENEWAL_PENDING) {
                entry.setStatus(entry.getValidTill().isAfter(date.plusDays(entry.getAlertDaysBefore()))
                        ? DrugLicense.Status.ACTIVE : DrugLicense.Status.EXPIRING_SOON);
            }
            boolean becameExpired = prior != DrugLicense.Status.EXPIRED && entry.getStatus() == DrugLicense.Status.EXPIRED;
            if (entry.getValidTill().isAfter(date.plusDays(entry.getAlertDaysBefore()))
                    || entry.getLastAlertSentOn() != null && !becameExpired) {
                continue;
            }

            var recipients = new LinkedHashSet<Long>();
            admins.forEach(user -> recipients.add(user.getId()));
            if (entry.getPharmacistUserId() != null) {
                users.findByIdAndDeletedAtIsNull(entry.getPharmacistUserId())
                        .filter(user -> user.canLogIn()).ifPresent(user -> recipients.add(user.getId()));
            }
            if (!recipients.isEmpty()) {
                notifications.notifyAll(recipients, Notification.Type.SYSTEM,
                        entry.getStatus() == DrugLicense.Status.EXPIRED ? "Licence expired" : "Licence expiry approaching",
                        entry.getLicenseNo() + " is valid through " + entry.getValidTill(), "LICENSE",
                        entry.getId(), "/support/licenses/" + entry.getId());
                entry.setLastAlertSentOn(date);
                sent++;
            }
        }
        return sent;
    }

    private AdverseEventReport requireEvent(Long id) {
        AdverseEventReport event = events.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Adverse event report", id));
        scopes.assertCanAccessOwner(event.getCreatedBy());
        return event;
    }

    private void assertBranch(Long branchId) {
        Long restricted = scopes.restrictedBranchId();
        if (restricted != null && !restricted.equals(branchId)) {
            throw new com.agency.crm.common.exception.AccessDeniedDataScopeException();
        }
    }
}
