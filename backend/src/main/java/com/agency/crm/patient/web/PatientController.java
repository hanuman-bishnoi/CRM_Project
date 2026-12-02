package com.agency.crm.patient.web;

import com.agency.crm.common.web.ActionResponse;
import com.agency.crm.common.web.PageResponse;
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
import com.agency.crm.patient.service.PatientService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/patients")
@RequiredArgsConstructor
@Tag(name = "Patients", description = "Patient profile, addresses, family, health data and consent")
public class PatientController {

    private final PatientService patientService;

    @GetMapping
    @PreAuthorize("hasAuthority('PATIENT_VIEW')")
    public PageResponse<PatientListItem> list(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) Boolean chronic,
            @RequestParam(required = false) Long assignedTo,
            @RequestParam(required = false) Patient.Status status,
            @PageableDefault(size = 25, sort = "createdAt", direction = Sort.Direction.DESC)
            Pageable pageable) {
        return PageResponse.of(patientService.search(query, chronic, assignedTo, status, pageable));
    }

    @GetMapping("/by-phone/{phone}")
    @PreAuthorize("hasAuthority('PATIENT_VIEW')")
    @Operation(summary = "Find a patient by phone, for the telecaller's call screen")
    public ResponseEntity<PatientResponse> byPhone(@PathVariable String phone) {
        return patientService.findByPhone(phone)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PATIENT_VIEW')")
    public PatientResponse get(@PathVariable Long id) {
        return patientService.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PATIENT_CREATE')")
    public PatientResponse create(@Valid @RequestBody PatientRequest request) {
        return patientService.create(request);
    }

    @PostMapping("/from-lead")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('LEAD_CONVERT')")
    @Operation(summary = "Convert a lead into a patient and mark the lead won")
    public PatientResponse convertFromLead(@Valid @RequestBody ConvertFromLeadRequest request) {
        return patientService.convertFromLead(request);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('PATIENT_EDIT')")
    public PatientResponse update(@PathVariable Long id, @Valid @RequestBody PatientRequest request) {
        return patientService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('PATIENT_DELETE')")
    public ActionResponse delete(@PathVariable Long id) {
        patientService.softDelete(id);
        return ActionResponse.ok("Patient deleted");
    }

    // ----------------------------------------------------------- addresses

    @GetMapping("/{id}/addresses")
    @PreAuthorize("hasAuthority('PATIENT_VIEW')")
    public List<AddressResponse> addresses(@PathVariable Long id) {
        return patientService.addresses(id);
    }

    @PostMapping("/{id}/addresses")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PATIENT_EDIT')")
    public AddressResponse addAddress(@PathVariable Long id,
                                      @Valid @RequestBody AddressRequest request) {
        return patientService.addAddress(id, request);
    }

    @PutMapping("/addresses/{addressId}")
    @PreAuthorize("hasAuthority('PATIENT_EDIT')")
    public AddressResponse updateAddress(@PathVariable Long addressId,
                                         @Valid @RequestBody AddressRequest request) {
        return patientService.updateAddress(addressId, request);
    }

    @DeleteMapping("/addresses/{addressId}")
    @PreAuthorize("hasAuthority('PATIENT_EDIT')")
    public ActionResponse deleteAddress(@PathVariable Long addressId) {
        patientService.deleteAddress(addressId);
        return ActionResponse.ok("Address deleted");
    }

    // ------------------------------------------------------ family members

    @GetMapping("/{id}/family")
    @PreAuthorize("hasAuthority('PATIENT_VIEW')")
    public List<FamilyMemberResponse> family(@PathVariable Long id) {
        return patientService.familyMembers(id);
    }

    @PostMapping("/{id}/family")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PATIENT_EDIT')")
    @Operation(summary = "Add a family member, optionally giving them their own patient record")
    public FamilyMemberResponse addFamilyMember(@PathVariable Long id,
                                                @Valid @RequestBody FamilyMemberRequest request) {
        return patientService.addFamilyMember(id, request);
    }

    @DeleteMapping("/family/{memberId}")
    @PreAuthorize("hasAuthority('PATIENT_EDIT')")
    public ActionResponse deleteFamilyMember(@PathVariable Long memberId) {
        patientService.deleteFamilyMember(memberId);
        return ActionResponse.ok("Family member removed");
    }

    // --------------------------------------------------------- health data

    @GetMapping("/{id}/conditions")
    @PreAuthorize("hasAuthority('PATIENT_HEALTH_VIEW')")
    @Operation(summary = "Chronic conditions",
            description = "Encrypted at rest; every read is written to the audit log.")
    public List<ConditionResponse> conditions(@PathVariable Long id) {
        return patientService.conditions(id);
    }

    @PostMapping("/{id}/conditions")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PATIENT_HEALTH_VIEW')")
    public ConditionResponse addCondition(@PathVariable Long id,
                                          @Valid @RequestBody ConditionRequest request) {
        return patientService.addCondition(id, request);
    }

    @PatchMapping("/conditions/{conditionId}/deactivate")
    @PreAuthorize("hasAuthority('PATIENT_HEALTH_VIEW')")
    public ActionResponse deactivateCondition(@PathVariable Long conditionId) {
        patientService.deactivateCondition(conditionId);
        return ActionResponse.ok("Condition marked inactive");
    }

    @GetMapping("/{id}/allergies")
    @PreAuthorize("hasAuthority('PATIENT_HEALTH_VIEW')")
    public List<AllergyResponse> allergies(@PathVariable Long id) {
        return patientService.allergies(id);
    }

    @PostMapping("/{id}/allergies")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PATIENT_HEALTH_VIEW')")
    public AllergyResponse addAllergy(@PathVariable Long id,
                                      @Valid @RequestBody AllergyRequest request) {
        return patientService.addAllergy(id, request);
    }

    @PatchMapping("/allergies/{allergyId}/deactivate")
    @PreAuthorize("hasAuthority('PATIENT_HEALTH_VIEW')")
    public ActionResponse deactivateAllergy(@PathVariable Long allergyId) {
        patientService.deactivateAllergy(allergyId);
        return ActionResponse.ok("Allergy marked inactive");
    }

    // ------------------------------------------------------------- consent

    @GetMapping("/{id}/consents")
    @PreAuthorize("hasAuthority('PATIENT_VIEW')")
    public List<ConsentResponse> consents(@PathVariable Long id) {
        return patientService.consents(id);
    }

    @PostMapping("/{id}/consents")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PATIENT_CONSENT_MANAGE')")
    @Operation(summary = "Record consent (DPDP Act trail)")
    public ConsentResponse recordConsent(@PathVariable Long id,
                                         @Valid @RequestBody ConsentRequest request) {
        return patientService.recordConsent(id, request);
    }

    @PostMapping("/{id}/consents/withdraw")
    @PreAuthorize("hasAuthority('PATIENT_CONSENT_MANAGE')")
    @Operation(summary = "Withdraw a consent and record the reason")
    public ConsentResponse withdrawConsent(@PathVariable Long id,
                                           @Valid @RequestBody WithdrawConsentRequest request) {
        return patientService.withdrawConsent(id, request);
    }
}
