package com.agency.crm.prescription.service;

import com.agency.crm.common.exception.DuplicateException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.util.MoneyUtil;
import com.agency.crm.prescription.dto.PrescriptionDtos.DoctorRequest;
import com.agency.crm.prescription.dto.PrescriptionDtos.DoctorResponse;
import com.agency.crm.prescription.entity.Doctor;
import com.agency.crm.prescription.repository.DoctorRepository;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/** Doctor master. Only a verified doctor may be given e-prescribe rights. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DoctorService {

    private final DoctorRepository doctorRepository;
    private final AuditService auditService;

    public Page<DoctorResponse> list(Pageable pageable) {
        return doctorRepository.findByDeletedAtIsNull(pageable).map(this::toResponse);
    }

    public List<DoctorResponse> activeDoctors() {
        return doctorRepository.findByActiveTrueAndDeletedAtIsNullOrderByNameAsc().stream()
                .map(this::toResponse)
                .toList();
    }

    public DoctorResponse get(Long id) {
        return toResponse(requireDoctor(id));
    }

    public Doctor requireDoctor(Long id) {
        return doctorRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Doctor", id));
    }

    @Transactional
    public DoctorResponse create(DoctorRequest request) {
        String registrationNo = request.registrationNo().trim().toUpperCase();
        if (doctorRepository.existsByRegistrationNoAndDeletedAtIsNull(registrationNo)) {
            throw new DuplicateException("A doctor with registration " + registrationNo
                    + " already exists");
        }
        Doctor doctor = new Doctor();
        doctor.setRegistrationNo(registrationNo);
        apply(doctor, request);
        // e-prescribe is only switched on after the registration is verified.
        doctor.setCanEPrescribe(false);

        Doctor saved = doctorRepository.save(doctor);
        auditService.record("Doctor", saved.getId(), AuditLog.Action.CREATE,
                "Added doctor " + saved.getName() + " (" + saved.getRegistrationNo() + ")");
        return toResponse(saved);
    }

    @Transactional
    public DoctorResponse update(Long id, DoctorRequest request) {
        Doctor doctor = requireDoctor(id);
        apply(doctor, request);
        Doctor saved = doctorRepository.save(doctor);
        auditService.record("Doctor", id, AuditLog.Action.UPDATE, "Updated doctor " + saved.getName());
        return toResponse(saved);
    }

    /** Verifies the registration and, optionally, grants e-prescribe rights. */
    @Transactional
    public DoctorResponse verify(Long id, boolean allowEPrescribe) {
        Doctor doctor = requireDoctor(id);
        doctor.setVerified(true);
        doctor.setVerifiedAt(Instant.now());
        doctor.setCanEPrescribe(allowEPrescribe);
        Doctor saved = doctorRepository.save(doctor);
        auditService.record("Doctor", id, AuditLog.Action.APPROVE,
                "Verified registration " + doctor.getRegistrationNo()
                        + (allowEPrescribe ? " with e-prescribe rights" : ""));
        return toResponse(saved);
    }

    private void apply(Doctor doctor, DoctorRequest request) {
        doctor.setUserId(request.userId());
        doctor.setName(request.name().trim());
        doctor.setRegistrationCouncil(request.registrationCouncil());
        doctor.setQualification(request.qualification());
        doctor.setSpeciality(request.speciality());
        doctor.setPhone(request.phone());
        doctor.setEmail(request.email());
        doctor.setClinicName(request.clinicName());
        doctor.setClinicAddress(request.clinicAddress());
        doctor.setCity(request.city());
        doctor.setState(request.state());
        doctor.setConsultationFee(MoneyUtil.nullSafe(request.consultationFee()));
        doctor.setPayoutPercent(MoneyUtil.nullSafe(request.payoutPercent()));
        doctor.setInternal(request.internal());
        doctor.setActive(request.active());
    }

    private DoctorResponse toResponse(Doctor doctor) {
        return new DoctorResponse(doctor.getId(), doctor.getUserId(), doctor.getName(),
                doctor.getRegistrationNo(), doctor.getRegistrationCouncil(),
                doctor.getQualification(), doctor.getSpeciality(), doctor.getPhone(),
                doctor.getEmail(), doctor.getClinicName(), doctor.getCity(),
                doctor.getConsultationFee(), doctor.getPayoutPercent(), doctor.isInternal(),
                doctor.isCanEPrescribe(), doctor.isVerified(), doctor.isActive());
    }
}
