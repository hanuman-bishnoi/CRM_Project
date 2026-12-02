package com.agency.crm.patient.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;

/** Lets one account order for parents or children (blueprint module 11). */
@Entity
@Table(name = "patient_family_members")
@Getter
@Setter
public class PatientFamilyMember extends TenantEntity {

    public enum Relation {
        SELF, SPOUSE, FATHER, MOTHER, SON, DAUGHTER, BROTHER, SISTER, GRANDPARENT, OTHER
    }

    public enum Gender { MALE, FEMALE, OTHER }

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    /** Set when the family member also has their own patient record. */
    @Column(name = "member_patient_id")
    private Long memberPatientId;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "relation", nullable = false, length = 30)
    private Relation relation = Relation.OTHER;

    @Enumerated(EnumType.STRING)
    @Column(name = "gender", length = 10)
    private Gender gender;

    @Column(name = "date_of_birth")
    private LocalDate dateOfBirth;

    @Column(name = "age_years")
    private Integer ageYears;

    @Column(name = "phone", length = 20)
    private String phone;

    @Column(name = "can_order_for", nullable = false)
    private boolean canOrderFor = true;
}
