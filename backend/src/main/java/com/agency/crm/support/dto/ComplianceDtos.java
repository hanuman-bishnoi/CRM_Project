package com.agency.crm.support.dto;

import com.agency.crm.support.entity.AdverseEventReport;
import com.agency.crm.support.entity.DrugLicense;
import jakarta.validation.constraints.*;

import java.time.LocalDate;

public final class ComplianceDtos {
    private ComplianceDtos() {}

    public record AdverseEventRequest(@Positive Long patientId, @Positive Long orderId,
            @Positive Long medicineId, @Positive Long batchId, @PastOrPresent LocalDate eventDate,
            @NotBlank @Size(max = 12000) String reactionDescription, @NotNull AdverseEventReport.Severity severity,
            AdverseEventReport.Outcome outcome, boolean hospitalizationRequired,
            @Size(max = 4000) String concomitantMedicines, AdverseEventReport.ReporterType reporterType,
            @Size(max = 150) String reporterName, @Size(max = 100) String reporterContact) {}

    public record AdverseEventReview(@NotNull AdverseEventReport.Status status,
            AdverseEventReport.Outcome outcome, @Size(max = 6000) String actionTaken,
            @Size(max = 150) String authorityName, @Size(max = 80) String authorityReference,
            @PastOrPresent LocalDate reportedToAuthorityOn) {}

    public record LicenseRequest(@NotNull DrugLicense.LicenseType licenseType,
            @NotBlank @Size(max = 80) String licenseNo, @NotBlank @Size(max = 200) String holderName,
            @Size(max = 200) String issuingAuthority, @Positive Long branchId, @Positive Long warehouseId,
            @Positive Long pharmacistUserId, @Size(max = 60) String pharmacistRegNo,
            @Size(max = 400) String premisesAddress, LocalDate issuedOn, LocalDate validFrom,
            @NotNull LocalDate validTill, LocalDate renewalAppliedOn, DrugLicense.Status status,
            @Min(0) @Max(365) Integer alertDaysBefore, @Size(max = 400) String notes) {}
}
