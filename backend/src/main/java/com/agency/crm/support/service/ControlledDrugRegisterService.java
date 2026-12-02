package com.agency.crm.support.service;

import com.agency.crm.common.excel.ExcelService;
import com.agency.crm.common.excel.ExcelService.Column;
import com.agency.crm.common.exception.AccessDeniedDataScopeException;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.security.DataScope;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.common.tenant.TenantService;
import com.agency.crm.inventory.entity.Medicine;
import com.agency.crm.inventory.repository.MedicineRepository;
import com.agency.crm.order.entity.Order;
import com.agency.crm.order.entity.OrderInvoice;
import com.agency.crm.order.entity.OrderItem;
import com.agency.crm.order.repository.OrderInvoiceRepository;
import com.agency.crm.patient.entity.Patient;
import com.agency.crm.patient.entity.PatientAddress;
import com.agency.crm.patient.repository.PatientAddressRepository;
import com.agency.crm.patient.repository.PatientRepository;
import com.agency.crm.prescription.entity.Doctor;
import com.agency.crm.prescription.entity.Prescription;
import com.agency.crm.prescription.repository.DoctorRepository;
import com.agency.crm.prescription.repository.PrescriptionRepository;
import com.agency.crm.support.entity.ControlledDrugEntry;
import com.agency.crm.support.repository.ControlledDrugEntryRepository;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import com.agency.crm.system.service.DocumentNumberService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ControlledDrugRegisterService {
    private static final int EXPORT_LIMIT = 10_000;
    private final ControlledDrugEntryRepository entries;
    private final MedicineRepository medicines;
    private final PatientRepository patients;
    private final PatientAddressRepository addresses;
    private final PrescriptionRepository prescriptions;
    private final DoctorRepository doctors;
    private final OrderInvoiceRepository invoices;
    private final TenantService tenants;
    private final DocumentNumberService numbers;
    private final AuditService audit;
    private final ExcelService excel;

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordDispatch(Order order, List<OrderItem> items) {
        var medicineIds = items.stream().map(OrderItem::getMedicineId).distinct().toList();
        var scheduleH1Ids = medicines.findAllById(medicineIds).stream()
                .filter(medicine -> medicine.getScheduleType() == Medicine.ScheduleType.SCHEDULE_H1)
                .map(Medicine::getId).collect(Collectors.toSet());
        var controlledItems = items.stream().filter(item -> scheduleH1Ids.contains(item.getMedicineId())).toList();
        if (controlledItems.isEmpty()) {
            return;
        }

        LocalDate date = LocalDate.now(ZoneId.of(tenants.getById(TenantContext.require()).getTimezone()));
        Prescription prescription = order.getPrescriptionId() == null ? null
                : prescriptions.findByIdAndDeletedAtIsNull(order.getPrescriptionId()).orElse(null);
        if (prescription == null || !order.getPatientId().equals(prescription.getPatientId())
                || prescription.getStatus() != Prescription.Status.APPROVED
                || prescription.getValidTill() == null || prescription.getValidTill().isBefore(date)) {
            throw new BusinessRuleException("REGISTER_RX_REQUIRED",
                    "Schedule H1 dispatch requires a valid approved prescription for the patient");
        }

        Patient patient = patients.findByIdAndDeletedAtIsNull(order.getPatientId())
                .orElseThrow(() -> new NotFoundException("Patient", order.getPatientId()));
        PatientAddress address = order.getAddressId() == null ? null : addresses
                .findByIdAndDeletedAtIsNull(order.getAddressId())
                .filter(value -> patient.getId().equals(value.getPatientId())).orElse(null);
        String addressText = address == null ? null : boundedAddress(address);
        Doctor doctor = prescription.getDoctorId() == null ? null
                : doctors.findByIdAndDeletedAtIsNull(prescription.getDoctorId()).orElse(null);
        String doctorName = doctor == null ? prescription.getDoctorNameRaw() : doctor.getName();
        String doctorNumber = doctor == null ? prescription.getDoctorRegNoRaw() : doctor.getRegistrationNo();
        if (doctorName == null || doctorName.isBlank() || doctorNumber == null || doctorNumber.isBlank()) {
            throw new BusinessRuleException("REGISTER_PRESCRIBER_REQUIRED",
                    "Record the prescriber's name and registration number before dispatching a Schedule H1 order");
        }

        Long actor = SecurityUtils.requireUserId();
        Long invoiceId = invoices.findLiveForOrder(order.getId()).map(OrderInvoice::getId).orElse(null);
        for (OrderItem item : controlledItems) {
            ControlledDrugEntry entry = new ControlledDrugEntry();
            entry.setEntryNo(numbers.nextSequence("DRUG_REGISTER_SCHEDULE_H1"));
            entry.setEntryDate(date);
            entry.setOrderId(order.getId());
            entry.setInvoiceId(invoiceId);
            entry.setMedicineId(item.getMedicineId());
            entry.setBatchId(item.getBatchId());
            entry.setBatchNo(item.getBatchNo());
            entry.setQuantity(item.getQuantity());
            entry.setPatientId(patient.getId());
            entry.setPatientName(patient.getName());
            entry.setPatientPhone(patient.getPhone());
            entry.setPatientAddress(addressText);
            entry.setPrescriptionId(prescription.getId());
            entry.setPrescriptionDate(prescription.getIssuedOn());
            entry.setDoctorName(doctorName);
            entry.setDoctorRegNo(doctorNumber);
            entry.setDispensedBy(actor);
            entries.save(entry);
        }
    }

    public Page<ControlledDrugEntry> list(LocalDate from, LocalDate through, Pageable page) {
        requireFullScope();
        Page<ControlledDrugEntry> result = entries.findAll(dateRange(from, through), page);
        audit.recordSensitive("ControlledDrugRegister", null, AuditLog.Action.VIEW_SENSITIVE,
                "Viewed controlled drug register");
        return result;
    }

    public byte[] export(LocalDate from, LocalDate through) {
        requireFullScope();
        var rows = entries.findAll(dateRange(from, through),
                PageRequest.of(0, EXPORT_LIMIT, Sort.by("entryDate", "entryNo")));
        if (rows.getTotalElements() > EXPORT_LIMIT) {
            throw new BusinessRuleException("REGISTER_EXPORT_LIMIT", "Choose a shorter date range");
        }
        List<Column<ControlledDrugEntry>> columns = List.of(
                new Column<>("Entry", ControlledDrugEntry::getEntryNo),
                new Column<>("Date", ControlledDrugEntry::getEntryDate),
                new Column<>("Register", ControlledDrugEntry::getRegisterType),
                new Column<>("Medicine ID", ControlledDrugEntry::getMedicineId),
                new Column<>("Batch", ControlledDrugEntry::getBatchNo),
                new Column<>("Quantity", ControlledDrugEntry::getQuantity),
                new Column<>("Order ID", ControlledDrugEntry::getOrderId),
                new Column<>("Invoice ID", ControlledDrugEntry::getInvoiceId),
                new Column<>("Patient", ControlledDrugEntry::getPatientName),
                new Column<>("Address", ControlledDrugEntry::getPatientAddress),
                new Column<>("Phone", ControlledDrugEntry::getPatientPhone),
                new Column<>("Prescription ID", ControlledDrugEntry::getPrescriptionId),
                new Column<>("Prescription date", ControlledDrugEntry::getPrescriptionDate),
                new Column<>("Prescriber", ControlledDrugEntry::getDoctorName),
                new Column<>("Prescriber registration", ControlledDrugEntry::getDoctorRegNo),
                new Column<>("Dispensed by", ControlledDrugEntry::getDispensedBy));
        byte[] workbook = excel.write("Controlled drug register", columns, rows.getContent());
        audit.recordSensitive("ControlledDrugRegister", null, AuditLog.Action.EXPORT,
                "Exported " + rows.getNumberOfElements() + " register entries");
        return workbook;
    }

    private Specification<ControlledDrugEntry> dateRange(LocalDate from, LocalDate through) {
        if (from != null && through != null && from.isAfter(through)) {
            throw new BusinessRuleException("INVALID_DATE_RANGE", "The start date must come before the end date");
        }
        Specification<ControlledDrugEntry> filter = (root, query, cb) -> cb.isNull(root.get("deletedAt"));
        if (from != null) {
            filter = filter.and((root, query, cb) -> cb.greaterThanOrEqualTo(root.get("entryDate"), from));
        }
        if (through != null) {
            filter = filter.and((root, query, cb) -> cb.lessThanOrEqualTo(root.get("entryDate"), through));
        }
        return filter;
    }

    private void requireFullScope() {
        if (SecurityUtils.requireUser().getDataScope() != DataScope.ALL) {
            throw new AccessDeniedDataScopeException();
        }
    }

    private String boundedAddress(PatientAddress address) {
        String joined = Stream.of(address.getLine1(), address.getLine2(), address.getCity(),
                        address.getState(), address.getPincode())
                .filter(Objects::nonNull).filter(part -> !part.isBlank()).collect(Collectors.joining(", "));
        return joined.substring(0, joined.offsetByCodePoints(0, Math.min(400, joined.codePointCount(0, joined.length()))));
    }
}
