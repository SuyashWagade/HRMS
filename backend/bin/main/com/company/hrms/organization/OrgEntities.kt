package com.company.hrms.organization

import jakarta.persistence.*
import java.time.Instant
import java.util.UUID

@Entity
@Table(name = "company")
class CompanyEntity(
    @Id
    val id: UUID = UUID.randomUUID(),
    var name: String,
    @Column(name = "legal_name")
    var legalName: String,
    @Column(name = "country_code")
    var countryCode: String = "IN",
    @Column(name = "state_name")
    var stateName: String = "Maharashtra",
    var timezone: String = "Asia/Kolkata",
    @Column(name = "working_week")
    var workingWeek: String = "MON_FRI",
    @Column(name = "leave_year_start_month")
    var leaveYearStartMonth: Short = 4,
    @Column(name = "updated_at")
    var updatedAt: Instant = Instant.now()
)

@Entity
@Table(name = "branches")
class BranchEntity(
    @Id
    val id: UUID = UUID.randomUUID(),
    @Column(name = "company_id", nullable = false)
    val companyId: UUID,
    @Column(nullable = false)
    var code: String,
    @Column(nullable = false)
    var name: String,
    @Column(name = "state_name", nullable = false)
    var stateName: String,
    @Column(nullable = false)
    var city: String,
    @Column(nullable = false)
    var timezone: String = "Asia/Kolkata",
    var address: String? = null,
    @Column(name = "is_active", nullable = false)
    var isActive: Boolean = true
)

@Entity
@Table(name = "departments")
class DepartmentEntity(
    @Id
    val id: UUID = UUID.randomUUID(),
    @Column(name = "company_id", nullable = false)
    val companyId: UUID,
    @Column(nullable = false)
    var code: String,
    @Column(nullable = false)
    var name: String,
    @Column(name = "parent_department_id")
    var parentDepartmentId: UUID? = null,
    @Column(name = "is_active", nullable = false)
    var isActive: Boolean = true
)

@Entity
@Table(name = "designations")
class DesignationEntity(
    @Id
    val id: UUID = UUID.randomUUID(),
    @Column(name = "company_id", nullable = false)
    val companyId: UUID,
    @Column(nullable = false)
    var code: String,
    @Column(nullable = false)
    var name: String,
    @Column(name = "level_rank", nullable = false)
    var levelRank: Int = 1,
    @Column(name = "is_active", nullable = false)
    var isActive: Boolean = true
)

