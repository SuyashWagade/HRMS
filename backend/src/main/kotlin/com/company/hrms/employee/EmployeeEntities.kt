package com.company.hrms.employee

import jakarta.persistence.*
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

enum class EmploymentType {
    FULL_TIME, PART_TIME, CONTRACT, INTERN
}

enum class EmployeeStatus {
    ACTIVE, PROBATION, CONFIRMED, NOTICE_PERIOD, RESIGNED, TERMINATED, INACTIVE
}

@Entity
@Table(name = "employees")
class EmployeeEntity(
    @Id
    val id: UUID = UUID.randomUUID(),

    @Column(name = "company_id", nullable = false)
    val companyId: UUID,

    @Column(name = "employee_code", nullable = false)
    val employeeCode: String,

    @Column(name = "first_name", nullable = false)
    var firstName: String,

    @Column(name = "middle_name")
    var middleName: String? = null,

    @Column(name = "last_name", nullable = false)
    var lastName: String,

    @Column(name = "work_email", nullable = false)
    var workEmail: String,

    @Column(name = "personal_email")
    var personalEmail: String? = null,

    @Column(name = "phone_number", nullable = false)
    var phoneNumber: String,

    @Column(name = "date_of_birth")
    var dateOfBirth: LocalDate? = null,

    var gender: String? = null,

    @Column(name = "branch_id", nullable = false)
    var branchId: UUID,

    @Column(name = "department_id", nullable = false)
    var departmentId: UUID,

    @Column(name = "designation_id", nullable = false)
    var designationId: UUID,

    @Column(name = "reporting_manager_id")
    var reportingManagerId: UUID? = null,

    @Enumerated(EnumType.STRING)
    @Column(name = "employment_type", nullable = false)
    var employmentType: EmploymentType,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    var status: EmployeeStatus,

    @Column(name = "date_of_joining", nullable = false)
    var dateOfJoining: LocalDate,

    @Column(name = "probation_end_date")
    var probationEndDate: LocalDate? = null,

    @Column(name = "confirmation_date")
    var confirmationDate: LocalDate? = null,

    @Column(name = "resignation_date")
    var resignationDate: LocalDate? = null,

    @Column(name = "exit_date")
    var exitDate: LocalDate? = null,

    @Column(name = "emergency_contact_name")
    var emergencyContactName: String? = null,

    @Column(name = "emergency_contact_relation")
    var emergencyContactRelation: String? = null,

    @Column(name = "emergency_contact_phone")
    var emergencyContactPhone: String? = null,

    @Column(name = "bank_name")
    var bankName: String? = null,

    @Column(name = "bank_ifsc")
    var bankIfsc: String? = null,

    @Column(name = "bank_account_number_enc")
    var bankAccountNumberEnc: String? = null,

    @Column(name = "pan_enc")
    var panEnc: String? = null,

    @Column(name = "uan_enc")
    var uanEnc: String? = null,

    @Column(name = "esic_number_enc")
    var esicNumberEnc: String? = null,

    @Column(name = "dpdp_consent_given_at")
    var dpdpConsentGivenAt: Instant? = null,

    @Column(name = "created_at", nullable = false)
    val createdAt: Instant = Instant.now(),

    @Column(name = "updated_at", nullable = false)
    var updatedAt: Instant = Instant.now()
)

@Entity
@Table(name = "employee_employment_history")
class EmployeeHistoryEntity(
    @Id
    val id: UUID = UUID.randomUUID(),

    @Column(name = "employee_id", nullable = false)
    val employeeId: UUID,

    @Column(name = "event_type", nullable = false)
    val eventType: String,

    @Column(name = "effective_date", nullable = false)
    val effectiveDate: LocalDate,

    @Column(name = "previous_status")
    val previousStatus: String? = null,

    @Column(name = "new_status")
    val newStatus: String? = null,

    @Column(name = "previous_department_id")
    val previousDepartmentId: UUID? = null,

    @Column(name = "new_department_id")
    val newDepartmentId: UUID? = null,

    @Column(name = "previous_designation_id")
    val previousDesignationId: UUID? = null,

    @Column(name = "new_designation_id")
    val newDesignationId: UUID? = null,

    @Column(name = "previous_manager_id")
    val previousManagerId: UUID? = null,

    @Column(name = "new_manager_id")
    val newManagerId: UUID? = null,

    val remarks: String? = null,

    @Column(name = "changed_by_user_id")
    val changedByUserId: UUID? = null,

    @Column(name = "created_at", nullable = false)
    val createdAt: Instant = Instant.now()
)

