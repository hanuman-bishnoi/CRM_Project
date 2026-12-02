package com.agency.crm.patient.service;

import com.agency.crm.auth.entity.User;
import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.DuplicateException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.security.DataScopeResolver;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.lead.entity.Lead;
import com.agency.crm.lead.service.LeadService;
import com.agency.crm.patient.dto.PatientDtos.AddressRequest;
import com.agency.crm.patient.dto.PatientDtos.AddressResponse;
import com.agency.crm.patient.dto.PatientDtos.AllergyRequest;
import com.agency.crm.patient.dto.PatientDtos.AllergyResponse;
import com.agency.crm.patient.dto.PatientDtos.ConditionRequest;
import com.agency.crm.patient.dto.PatientDtos.ConditionResponse;
import com.agency.crm.patient.dto.PatientDtos.ConsentRequest;
import com.agency.crm.patient.dto.PatientDtos.ConsentResponse;
import com.agency.crm.patient.dto.PatientDtos.ConvertFromLeadRequest;
import com.agency.crm.patient.dto.PatientDtos.FamilyMemberRequest;
import com.agency.crm.patient.dto.PatientDtos.FamilyMemberResponse;
import com.agency.crm.patient.dto.PatientDtos.PatientListItem;
import com.agency.crm.patient.dto.PatientDtos.PatientRequest;
import com.agency.crm.patient.dto.PatientDtos.PatientResponse;
import com.agency.crm.patient.dto.PatientDtos.WithdrawConsentRequest;
import com.agency.crm.patient.entity.Patient;
import com.agency.crm.patient.entity.PatientAddress;
import com.agency.crm.patient.entity.PatientAllergy;
import com.agency.crm.patient.entity.PatientCondition;
import com.agency.crm.patient.entity.PatientConsent;
import com.agency.crm.patient.entity.PatientFamilyMember;
import com.agency.crm.patient.repository.PatientAddressRepository;
import com.agency.crm.patient.repository.PatientAllergyRepository;
import com.agency.crm.patient.repository.PatientConditionRepository;
import com.agency.crm.patient.repository.PatientConsentRepository;
import com.agency.crm.patient.repository.PatientFamilyMemberRepository;
import com.agency.crm.patient.repository.PatientRepository;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Patient profile, addresses, family members, conditions, allergies and consent
 * (blueprint module 11).
 *
 * <p>Conditions, allergies and notes are encrypted columns, and every read of
 * them is written to the audit log, as blueprint 7.8 requires.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class PatientService {

    private static final String ENTITY = "Patient";

    private final PatientRepository patientRepository;
    private final PatientAddressRepository addressRepository;
    private final PatientFamilyMemberRepository familyRepository;
    private final PatientConditionRepository conditionRepository;
    private final PatientAllergyRepository allergyRepository;
    private final PatientConsentRepository consentRepository;
    private final UserRepository userRepository;
    private final LeadService leadService;
    private final DataScopeResolver dataScopeResolver;
    private final AuditService auditService;

    // ------------------------------------------------------------- queries

    public Page<PatientListItem> search(String query, Boolean chronic, Long assignedTo,
                                        Patient.Status status, Pageable pageable) {
        Specification<Patient> specification = (root, criteriaQuery, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(builder.isNull(root.get("deletedAt")));

            if (query != null && !query.isBlank()) {
                String like = "%" + query.trim().toLowerCase() + "%";
                predicates.add(builder.or(
                        builder.like(builder.lower(root.get("name")), like),
                        builder.like(root.get("phone"), like),
                        builder.like(builder.lower(root.get("patientCode")), like)));
            }
            if (chronic != null) {
                predicates.add(builder.equal(root.get("chronic"), chronic));
            }
            if (assignedTo != null) {
                dataScopeResolver.assertCanAccessOwner(assignedTo);
                predicates.add(builder.equal(root.get("assignedTo"), assignedTo));
            } else {
                dataScopeResolver.visibleUserIds().ifPresent(ids -> predicates.add(ids.isEmpty()
                        ? builder.disjunction()
                        : builder.or(root.get("assignedTo").in(ids),
                                builder.isNull(root.get("assignedTo")))));
            }
            if (status != null) {
                predicates.add(builder.equal(root.get("status"), status));
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };

        return patientRepository.findAll(specification, pageable).map(this::toListItem);
    }

    public Patient getEntity(Long id) {
        return patientRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException(ENTITY, id));
    }

    public PatientResponse get(Long id) {
        return toResponse(getAccessibleEntity(id));
    }

    public Patient getAccessibleEntity(Long id) {
        Patient patient = getEntity(id);
        var caller = SecurityUtils.requireUser();
        if ("DOCTOR".equals(caller.getRoleCode())
                && patientRepository.hasDoctorAppointment(patient.getTenantId(), id, caller.getId())) {
            return patient;
        }
        dataScopeResolver.assertCanAccessOwner(patient.getAssignedTo());
        return patient;
    }

    public Optional<PatientResponse> findByPhone(String phone) {
        return patientRepository.findByPhoneAndDeletedAtIsNull(phone).map(patient -> get(patient.getId()));
    }

    // -------------------------------------------------------------- writes

    @Transactional
    public PatientResponse create(PatientRequest request) {
        patientRepository.findByPhoneAndDeletedAtIsNull(request.phone().trim())
                .ifPresent(existing -> {
                    throw new DuplicateException("A patient with this phone already exists: "
                            + existing.getName(), "phone", request.phone(), existing.getId());
                });

        Patient patient = new Patient();
        patient.setPatientCode(nextPatientCode());
        apply(patient, request);
        if (patient.getAssignedTo() == null) {
            patient.setAssignedTo(SecurityUtils.currentUserId());
        }

        Patient saved = patientRepository.save(patient);

        if (request.address() != null) {
            PatientAddress address = saveAddress(saved.getId(), request.address(), true);
            saved.setPrimaryAddressId(address.getId());
            patientRepository.save(saved);
        }

        auditService.record(ENTITY, saved.getId(), AuditLog.Action.CREATE,
                "Created patient " + saved.getPatientCode());
        return toResponse(saved);
    }

    @Transactional
    public PatientResponse update(Long id, PatientRequest request) {
        Patient patient = getEntity(id);
        dataScopeResolver.assertCanAccessOwner(patient.getAssignedTo());

        if (!patient.getPhone().equals(request.phone().trim())) {
            patientRepository.findByPhoneAndDeletedAtIsNull(request.phone().trim())
                    .filter(other -> !other.getId().equals(id))
                    .ifPresent(other -> {
                        throw new DuplicateException("Another patient already uses this phone",
                                "phone", request.phone(), other.getId());
                    });
        }

        apply(patient, request);
        Patient saved = patientRepository.save(patient);
        auditService.record(ENTITY, id, AuditLog.Action.UPDATE, "Updated patient " + saved.getPatientCode());
        return toResponse(saved);
    }

    /** Lead to patient conversion (blueprint screen LD-20). */
    @Transactional
    public PatientResponse convertFromLead(ConvertFromLeadRequest request) {
        Lead lead = leadService.getEntity(request.leadId());
        dataScopeResolver.assertCanAccessOwner(lead.getAssignedTo());

        Optional<Patient> existing = patientRepository.findByLeadIdAndDeletedAtIsNull(lead.getId());
        if (existing.isPresent()) {
            return toResponse(existing.get());
        }
        patientRepository.findByPhoneAndDeletedAtIsNull(lead.getPhone())
                .ifPresent(patient -> {
                    throw new DuplicateException("A patient with this phone already exists: "
                            + patient.getName(), "phone", lead.getPhone(), patient.getId());
                });

        Patient patient = new Patient();
        patient.setPatientCode(nextPatientCode());
        patient.setName(lead.getName());
        patient.setPhone(lead.getPhone());
        patient.setAltPhone(lead.getAltPhone());
        patient.setEmail(lead.getEmail());
        patient.setLeadId(lead.getId());
        patient.setBranchId(lead.getBranchId());
        patient.setChronic(request.chronic());
        patient.setAssignedTo(request.keepAssignee() && lead.getAssignedTo() != null
                ? lead.getAssignedTo()
                : SecurityUtils.currentUserId());

        Patient saved = patientRepository.save(patient);

        AddressRequest addressRequest = request.address();
        if (addressRequest == null && lead.getCity() != null && lead.getAddress() != null) {
            addressRequest = new AddressRequest("HOME", lead.getName(), lead.getPhone(),
                    lead.getAddress(), null, null, lead.getCity(),
                    lead.getState() == null ? "" : lead.getState(), null,
                    lead.getPincode() == null ? "000000" : lead.getPincode(),
                    null, null, true, null);
        }
        if (addressRequest != null && addressRequest.pincode() != null
                && addressRequest.pincode().matches("^\\d{6}$")) {
            PatientAddress address = saveAddress(saved.getId(), addressRequest, true);
            saved.setPrimaryAddressId(address.getId());
            patientRepository.save(saved);
        }

        leadService.markConverted(lead.getId(), saved.getId(), null,
                "Converted to patient " + saved.getPatientCode());
        auditService.record(ENTITY, saved.getId(), AuditLog.Action.CREATE,
                "Converted lead " + lead.getId() + " to patient " + saved.getPatientCode());
        return toResponse(saved);
    }

    @Transactional
    public void softDelete(Long id) {
        Patient patient = getAccessibleEntity(id);
        patient.softDelete();
        patient.setStatus(Patient.Status.INACTIVE);
        patientRepository.save(patient);
        auditService.record(ENTITY, id, AuditLog.Action.DELETE, "Deleted patient " + patient.getPatientCode());
    }

    // ----------------------------------------------------------- addresses

    public List<AddressResponse> addresses(Long patientId) {
        getAccessibleEntity(patientId);
        return addressRepository
                .findByPatientIdAndDeletedAtIsNullOrderByDefaultAddressDescIdAsc(patientId).stream()
                .map(this::toAddressResponse)
                .toList();
    }

    @Transactional
    public AddressResponse addAddress(Long patientId, AddressRequest request) {
        Patient patient = getAccessibleEntity(patientId);
        boolean first = addressRepository.countByPatientIdAndDeletedAtIsNull(patientId) == 0;
        PatientAddress address = saveAddress(patientId, request, first || request.defaultAddress());

        if (address.isDefaultAddress()) {
            patient.setPrimaryAddressId(address.getId());
            patientRepository.save(patient);
        }
        return toAddressResponse(address);
    }

    @Transactional
    public AddressResponse updateAddress(Long addressId, AddressRequest request) {
        PatientAddress address = addressRepository.findByIdAndDeletedAtIsNull(addressId)
                .orElseThrow(() -> new NotFoundException("Address", addressId));
        getAccessibleEntity(address.getPatientId());
        applyAddress(address, request);
        if (request.defaultAddress()) {
            clearOtherDefaults(address.getPatientId(), addressId);
            address.setDefaultAddress(true);
            patientRepository.findByIdAndDeletedAtIsNull(address.getPatientId()).ifPresent(patient -> {
                patient.setPrimaryAddressId(addressId);
                patientRepository.save(patient);
            });
        }
        return toAddressResponse(addressRepository.save(address));
    }

    @Transactional
    public void deleteAddress(Long addressId) {
        PatientAddress address = addressRepository.findByIdAndDeletedAtIsNull(addressId)
                .orElseThrow(() -> new NotFoundException("Address", addressId));
        getAccessibleEntity(address.getPatientId());
        if (address.isDefaultAddress()
                && addressRepository.countByPatientIdAndDeletedAtIsNull(address.getPatientId()) > 1) {
            throw new BusinessRuleException("DEFAULT_ADDRESS",
                    "Set another address as default before deleting this one");
        }
        address.softDelete();
        addressRepository.save(address);
    }

    private PatientAddress saveAddress(Long patientId, AddressRequest request, boolean makeDefault) {
        PatientAddress address = new PatientAddress();
        address.setPatientId(patientId);
        applyAddress(address, request);
        if (makeDefault) {
            clearOtherDefaults(patientId, null);
            address.setDefaultAddress(true);
        }
        return addressRepository.save(address);
    }

    private void applyAddress(PatientAddress address, AddressRequest request) {
        address.setLabel(request.label() == null || request.label().isBlank()
                ? PatientAddress.Label.HOME
                : PatientAddress.Label.valueOf(request.label().trim().toUpperCase()));
        address.setContactName(request.contactName());
        address.setContactPhone(blankToNull(request.contactPhone()));
        address.setLine1(request.line1().trim());
        address.setLine2(request.line2());
        address.setLandmark(request.landmark());
        address.setCity(request.city().trim());
        address.setState(request.state().trim());
        address.setStateCode(blankToNull(request.stateCode()));
        address.setPincode(request.pincode().trim());
        address.setLatitude(request.latitude());
        address.setLongitude(request.longitude());
        address.setDeliveryInstructions(request.deliveryInstructions());
    }

    private void clearOtherDefaults(Long patientId, Long keepId) {
        addressRepository.findByPatientIdAndDeletedAtIsNullOrderByDefaultAddressDescIdAsc(patientId)
                .stream()
                .filter(PatientAddress::isDefaultAddress)
                .filter(address -> keepId == null || !address.getId().equals(keepId))
                .forEach(address -> {
                    address.setDefaultAddress(false);
                    addressRepository.save(address);
                });
    }

    // ------------------------------------------------------ family members

    public List<FamilyMemberResponse> familyMembers(Long patientId) {
        getAccessibleEntity(patientId);
        return familyRepository.findByPatientIdAndDeletedAtIsNullOrderByNameAsc(patientId).stream()
                .map(this::toFamilyResponse)
                .toList();
    }

    @Transactional
    public FamilyMemberResponse addFamilyMember(Long patientId, FamilyMemberRequest request) {
        Patient patient = getAccessibleEntity(patientId);

        PatientFamilyMember member = new PatientFamilyMember();
        member.setPatientId(patientId);
        member.setName(request.name().trim());
        member.setRelation(PatientFamilyMember.Relation.valueOf(request.relation().trim().toUpperCase()));
        member.setGender(request.gender() == null || request.gender().isBlank() ? null
                : PatientFamilyMember.Gender.valueOf(request.gender().trim().toUpperCase()));
        member.setDateOfBirth(request.dateOfBirth());
        member.setAgeYears(request.ageYears());
        member.setPhone(blankToNull(request.phone()));
        member.setCanOrderFor(request.canOrderFor());

        if (request.createPatientRecord() && request.phone() != null && !request.phone().isBlank()) {
            Patient memberPatient = new Patient();
            memberPatient.setPatientCode(nextPatientCode());
            memberPatient.setName(request.name().trim());
            memberPatient.setPhone(request.phone().trim());
            memberPatient.setDateOfBirth(request.dateOfBirth());
            memberPatient.setAgeYears(request.ageYears());
            memberPatient.setAssignedTo(patient.getAssignedTo());
            memberPatient.setBranchId(patient.getBranchId());
            member.setMemberPatientId(patientRepository.save(memberPatient).getId());
        }

        return toFamilyResponse(familyRepository.save(member));
    }

    @Transactional
    public void deleteFamilyMember(Long memberId) {
        PatientFamilyMember member = familyRepository.findByIdAndDeletedAtIsNull(memberId)
                .orElseThrow(() -> new NotFoundException("Family member", memberId));
        getAccessibleEntity(member.getPatientId());
        member.softDelete();
        familyRepository.save(member);
    }

    // ------------------------------------------- conditions and allergies

    /**
     * Health data read. Requires PATIENT_HEALTH_VIEW and is always audited.
     */
    @Transactional
    public List<ConditionResponse> conditions(Long patientId) {
        SecurityUtils.requirePermission("PATIENT_HEALTH_VIEW");
        getAccessibleEntity(patientId);
        auditService.recordSensitive("PatientCondition", patientId,
                AuditLog.Action.VIEW_SENSITIVE, "Viewed conditions for patient " + patientId);
        return conditionRepository.findByPatientIdAndDeletedAtIsNullOrderByDiagnosedOnDesc(patientId)
                .stream()
                .map(this::toConditionResponse)
                .toList();
    }

    @Transactional
    public ConditionResponse addCondition(Long patientId, ConditionRequest request) {
        SecurityUtils.requirePermission("PATIENT_HEALTH_VIEW");
        Patient patient = getAccessibleEntity(patientId);

        PatientCondition condition = new PatientCondition();
        condition.setPatientId(patientId);
        condition.setConditionName(request.conditionName().trim());
        condition.setConditionCode(request.conditionCode());
        condition.setSeverity(request.severity() == null || request.severity().isBlank() ? null
                : PatientCondition.Severity.valueOf(request.severity().trim().toUpperCase()));
        condition.setDiagnosedOn(request.diagnosedOn());
        condition.setChronic(request.chronic());
        condition.setNotes(request.notes());
        condition.setRecordedBy(SecurityUtils.currentUserId());

        PatientCondition saved = conditionRepository.save(condition);

        if (request.chronic() && !patient.isChronic()) {
            patient.setChronic(true);
            patientRepository.save(patient);
        }

        auditService.recordSensitive("PatientCondition", saved.getId(), AuditLog.Action.CREATE,
                "Recorded a condition for patient " + patientId);
        return toConditionResponse(saved);
    }

    @Transactional
    public void deactivateCondition(Long conditionId) {
        PatientCondition condition = conditionRepository.findByIdAndDeletedAtIsNull(conditionId)
                .orElseThrow(() -> new NotFoundException("Condition", conditionId));
        getAccessibleEntity(condition.getPatientId());
        condition.setActive(false);
        conditionRepository.save(condition);
    }

    @Transactional
    public List<AllergyResponse> allergies(Long patientId) {
        SecurityUtils.requirePermission("PATIENT_HEALTH_VIEW");
        getAccessibleEntity(patientId);
        auditService.recordSensitive("PatientAllergy", patientId,
                AuditLog.Action.VIEW_SENSITIVE, "Viewed allergies for patient " + patientId);
        return allergyRepository.findByPatientIdAndDeletedAtIsNullOrderBySeverityDesc(patientId).stream()
                .map(this::toAllergyResponse)
                .toList();
    }

    @Transactional
    public AllergyResponse addAllergy(Long patientId, AllergyRequest request) {
        SecurityUtils.requirePermission("PATIENT_HEALTH_VIEW");
        getAccessibleEntity(patientId);

        PatientAllergy allergy = new PatientAllergy();
        allergy.setPatientId(patientId);
        allergy.setAllergen(request.allergen().trim());
        allergy.setAllergyType(PatientAllergy.AllergyType.valueOf(
                request.allergyType().trim().toUpperCase()));
        allergy.setReaction(request.reaction());
        allergy.setSeverity(PatientAllergy.Severity.valueOf(request.severity().trim().toUpperCase()));
        allergy.setSaltId(request.saltId());
        allergy.setRecordedBy(SecurityUtils.currentUserId());

        PatientAllergy saved = allergyRepository.save(allergy);
        auditService.recordSensitive("PatientAllergy", saved.getId(), AuditLog.Action.CREATE,
                "Recorded an allergy for patient " + patientId);
        return toAllergyResponse(saved);
    }

    @Transactional
    public void deactivateAllergy(Long allergyId) {
        PatientAllergy allergy = allergyRepository.findByIdAndDeletedAtIsNull(allergyId)
                .orElseThrow(() -> new NotFoundException("Allergy", allergyId));
        getAccessibleEntity(allergy.getPatientId());
        allergy.setActive(false);
        allergyRepository.save(allergy);
    }

    /** Used by prescription verification to flag a conflicting salt. */
    public List<PatientAllergy> activeDrugAllergies(Long patientId, List<Long> saltIds) {
        if (saltIds == null || saltIds.isEmpty()) {
            return List.of();
        }
        return allergyRepository.findByPatientIdAndSaltIdInAndActiveTrueAndDeletedAtIsNull(
                patientId, saltIds);
    }

    // ------------------------------------------------------------- consent

    @Transactional
    public List<ConsentResponse> consents(Long patientId) {
        getAccessibleEntity(patientId);
        auditService.recordSensitive("Patient", patientId, AuditLog.Action.VIEW_SENSITIVE, "Viewed patient consents");
        return consentRepository.findByPatientIdAndDeletedAtIsNullOrderByCreatedAtDesc(patientId).stream()
                .map(this::toConsentResponse)
                .toList();
    }

    @Transactional
    public ConsentResponse recordConsent(Long patientId, ConsentRequest request) {
        getAccessibleEntity(patientId);

        PatientConsent consent = new PatientConsent();
        consent.setPatientId(patientId);
        consent.setConsentType(PatientConsent.ConsentType.valueOf(
                request.consentType().trim().toUpperCase()));
        consent.setGranted(Boolean.TRUE.equals(request.granted()));
        consent.setPurpose(request.purpose());
        consent.setChannel(request.channel() == null || request.channel().isBlank()
                ? PatientConsent.Channel.VERBAL_CALL
                : PatientConsent.Channel.valueOf(request.channel().trim().toUpperCase()));
        consent.setGrantedAt(consent.isGranted() ? Instant.now() : null);
        consent.setRecordedBy(SecurityUtils.currentUserId());
        consent.setPolicyVersion(request.policyVersion());
        consent.setEvidenceFileId(request.evidenceFileId());

        PatientConsent saved = consentRepository.save(consent);
        auditService.recordSensitive("PatientConsent", saved.getId(), AuditLog.Action.CREATE,
                "Consent " + saved.getConsentType() + " = " + saved.isGranted()
                        + " for patient " + patientId);
        return toConsentResponse(saved);
    }

    @Transactional
    public ConsentResponse withdrawConsent(Long patientId, WithdrawConsentRequest request) {
        getAccessibleEntity(patientId);
        PatientConsent.ConsentType type = PatientConsent.ConsentType.valueOf(
                request.consentType().trim().toUpperCase());

        PatientConsent consent = consentRepository
                .findFirstByPatientIdAndConsentTypeAndDeletedAtIsNullOrderByCreatedAtDesc(patientId, type)
                .orElseThrow(() -> new NotFoundException(
                        "No " + type + " consent recorded for this patient"));

        consent.setWithdrawnAt(Instant.now());
        consent.setWithdrawalReason(request.reason());
        PatientConsent saved = consentRepository.save(consent);

        auditService.recordSensitive("PatientConsent", saved.getId(), AuditLog.Action.CONSENT_WITHDRAWN,
                "Withdrew " + type + " consent for patient " + patientId + ": " + request.reason());
        return toConsentResponse(saved);
    }

    /** True when the patient agreed to this, used before recording a call or sending a reminder. */
    public boolean hasActiveConsent(Long patientId, PatientConsent.ConsentType type) {
        return consentRepository
                .findFirstByPatientIdAndConsentTypeAndDeletedAtIsNullOrderByCreatedAtDesc(patientId, type)
                .map(PatientConsent::isActive)
                .orElse(false);
    }

    /** Keeps the order counters on the patient in step. */
    @Transactional
    public void recordOrder(Long patientId, BigDecimal orderValue) {
        patientRepository.recordOrder(patientId, orderValue, Instant.now());
    }

    public List<Patient> chronicPatients() {
        return patientRepository.findByChronicTrueAndStatusAndDeletedAtIsNull(Patient.Status.ACTIVE);
    }

    // ------------------------------------------------------------- helpers

    private void apply(Patient patient, PatientRequest request) {
        patient.setName(request.name().trim());
        patient.setPhone(request.phone().trim());
        patient.setAltPhone(blankToNull(request.altPhone()));
        patient.setEmail(blankToNull(request.email()));
        patient.setGender(request.gender() == null || request.gender().isBlank() ? null
                : Patient.Gender.valueOf(request.gender().trim().toUpperCase()));
        patient.setDateOfBirth(request.dateOfBirth());
        patient.setAgeYears(request.ageYears() != null ? request.ageYears()
                : request.dateOfBirth() == null ? null
                        : (int) ChronoUnit.YEARS.between(request.dateOfBirth(), LocalDate.now()));
        patient.setBloodGroup(blankToNull(request.bloodGroup()));
        patient.setHeightCm(request.heightCm());
        patient.setWeightKg(request.weightKg());
        patient.setLeadId(request.leadId());
        patient.setAssignedTo(request.assignedTo());
        patient.setBranchId(request.branchId());
        patient.setChronic(request.chronic());
        patient.setChronicSummary(request.chronicSummary());
        patient.setPreferredLanguage(request.preferredLanguage() == null
                || request.preferredLanguage().isBlank() ? "EN" : request.preferredLanguage());
        patient.setPreferredCallTime(request.preferredCallTime());
        patient.setNotes(request.notes());
    }

    private String nextPatientCode() {
        long count = patientRepository.count() + 1;
        String candidate = "PT%06d".formatted(count);
        while (patientRepository.existsByPatientCodeAndDeletedAtIsNull(candidate)) {
            count++;
            candidate = "PT%06d".formatted(count);
        }
        return candidate;
    }

    private PatientListItem toListItem(Patient patient) {
        String city = patient.getPrimaryAddressId() == null ? null
                : addressRepository.findByIdAndDeletedAtIsNull(patient.getPrimaryAddressId())
                        .map(PatientAddress::getCity).orElse(null);
        return new PatientListItem(patient.getId(), patient.getPatientCode(), patient.getName(),
                patient.getPhone(), city, patient.isChronic(), patient.getTotalOrders(),
                patient.getLifetimeValue(), patient.getLastOrderAt(), patient.getStatus().name(),
                userName(patient.getAssignedTo()));
    }

    public PatientResponse toResponse(Patient patient) {
        List<AddressResponse> addresses = addressRepository
                .findByPatientIdAndDeletedAtIsNullOrderByDefaultAddressDescIdAsc(patient.getId()).stream()
                .map(this::toAddressResponse)
                .toList();

        return new PatientResponse(patient.getId(), patient.getPatientCode(), patient.getName(),
                patient.getPhone(), patient.getAltPhone(), patient.getEmail(),
                patient.getGender() == null ? null : patient.getGender().name(),
                patient.getDateOfBirth(), patient.getAgeYears(), patient.getBloodGroup(),
                patient.getHeightCm(), patient.getWeightKg(), patient.getLeadId(),
                patient.getPrimaryAddressId(), patient.getAssignedTo(),
                userName(patient.getAssignedTo()), patient.getBranchId(), patient.isChronic(),
                patient.getChronicSummary(), patient.getPreferredLanguage(),
                patient.getPreferredCallTime(), patient.getTotalOrders(), patient.getLifetimeValue(),
                patient.getLastOrderAt(), patient.getStatus().name(), addresses, patient.getCreatedAt());
    }

    private AddressResponse toAddressResponse(PatientAddress address) {
        return new AddressResponse(address.getId(), address.getLabel().name(), address.getContactName(),
                address.getContactPhone(), address.getLine1(), address.getLine2(), address.getLandmark(),
                address.getCity(), address.getState(), address.getStateCode(), address.getPincode(),
                address.isDefaultAddress(), address.getDeliveryInstructions(), address.formatted());
    }

    private FamilyMemberResponse toFamilyResponse(PatientFamilyMember member) {
        return new FamilyMemberResponse(member.getId(), member.getMemberPatientId(), member.getName(),
                member.getRelation().name(),
                member.getGender() == null ? null : member.getGender().name(),
                member.getDateOfBirth(), member.getAgeYears(), member.getPhone(), member.isCanOrderFor());
    }

    private ConditionResponse toConditionResponse(PatientCondition condition) {
        return new ConditionResponse(condition.getId(), condition.getConditionName(),
                condition.getConditionCode(),
                condition.getSeverity() == null ? null : condition.getSeverity().name(),
                condition.getDiagnosedOn(), condition.isChronic(), condition.isActive(),
                condition.getNotes(), userName(condition.getRecordedBy()));
    }

    private AllergyResponse toAllergyResponse(PatientAllergy allergy) {
        return new AllergyResponse(allergy.getId(), allergy.getAllergen(),
                allergy.getAllergyType().name(), allergy.getReaction(), allergy.getSeverity().name(),
                allergy.getSaltId(), allergy.isActive(), userName(allergy.getRecordedBy()));
    }

    private ConsentResponse toConsentResponse(PatientConsent consent) {
        return new ConsentResponse(consent.getId(), consent.getConsentType().name(), consent.isGranted(),
                consent.getPurpose(), consent.getChannel().name(), consent.getGrantedAt(),
                consent.getWithdrawnAt(), consent.getWithdrawalReason(), consent.getPolicyVersion(),
                consent.isActive());
    }

    private String userName(Long userId) {
        return userId == null ? null
                : userRepository.findByIdAndDeletedAtIsNull(userId).map(User::getName).orElse(null);
    }

    private String blankToNull(String value) {
        return Optional.ofNullable(value).map(String::trim).filter(text -> !text.isEmpty()).orElse(null);
    }
}
