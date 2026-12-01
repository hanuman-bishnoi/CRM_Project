package com.agency.crm.hr.entity;

import com.agency.crm.common.crypto.AesStringConverter;
import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;

/** Employee master. PAN, Aadhaar and bank details are encrypted at rest. */
@Entity
@Table(name = "employees")
@Getter
@Setter
public class Employee extends TenantEntity {

    public enum Gender { MALE, FEMALE, OTHER }

    public enum EmploymentType { FULL_TIME, PART_TIME, CONTRACT, INTERN, CONSULTANT }

    public enum Status { ACTIVE, ON_NOTICE, EXITED, SUSPENDED, ABSCONDED }

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "employee_code", nullable = false, length = 40)
    private String employeeCode;

    @Column(name = "first_name", nullable = false, length = 80)
    private String firstName;

    @Column(name = "last_name", length = 80)
    private String lastName;

    @Column(name = "date_of_birth")
    private LocalDate dateOfBirth;

    @Enumerated(EnumType.STRING)
    @Column(name = "gender", length = 10)
    private Gender gender;

    @Column(name = "personal_email", length = 150)
    private String personalEmail;

    @Column(name = "personal_phone", length = 20)
    private String personalPhone;

    @Column(name = "emergency_contact_name", length = 120)
    private String emergencyContactName;

    @Column(name = "emergency_contact_phone", length = 20)
    private String emergencyContactPhone;

    @Column(name = "blood_group", length = 5)
    private String bloodGroup;

    @Column(name = "marital_status", length = 20)
    private String maritalStatus;

    @Column(name = "current_address", length = 300)
    private String currentAddress;

    @Column(name = "permanent_address", length = 300)
    private String permanentAddress;

    @Column(name = "city", length = 80)
    private String city;

    @Column(name = "state", length = 80)
    private String state;

    @Column(name = "pincode", length = 6)
    private String pincode;

    @Convert(converter = AesStringConverter.class)
    @Column(name = "pan_enc", length = 400)
    private String pan;

    @Convert(converter = AesStringConverter.class)
    @Column(name = "aadhaar_enc", length = 400)
    private String aadhaar;

    @Convert(converter = AesStringConverter.class)
    @Column(name = "bank_account_enc", length = 400)
    private String bankAccountNumber;

    @Convert(converter = AesStringConverter.class)
    @Column(name = "bank_ifsc_enc", length = 400)
    private String bankIfsc;

    @Column(name = "bank_name", length = 120)
    private String bankName;

    @Column(name = "uan_number", length = 30)
    private String uanNumber;

    @Column(name = "esic_number", length = 30)
    private String esicNumber;

    @Column(name = "branch_id")
    private Long branchId;

    @Column(name = "department_id")
    private Long departmentId;

    @Column(name = "designation_id")
    private Long designationId;

    @Column(name = "reporting_to")
    private Long reportingTo;

    @Enumerated(EnumType.STRING)
    @Column(name = "employment_type", nullable = false, length = 20)
    private EmploymentType employmentType = EmploymentType.FULL_TIME;

    @Column(name = "joined_on", nullable = false)
    private LocalDate joinedOn;

    @Column(name = "probation_till")
    private LocalDate probationTill;

    @Column(name = "confirmed_on")
    private LocalDate confirmedOn;

    @Column(name = "exit_date")
    private LocalDate exitDate;

    @Column(name = "exit_reason", length = 300)
    private String exitReason;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.ACTIVE;

    @Column(name = "photo_file_id")
    private Long photoFileId;

    public String fullName() {
        return lastName == null || lastName.isBlank() ? firstName : firstName + " " + lastName;
    }

    public boolean isEmployed() {
        return status == Status.ACTIVE || status == Status.ON_NOTICE;
    }
}
