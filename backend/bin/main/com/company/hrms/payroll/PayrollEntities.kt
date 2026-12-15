package com.company.hrms.payroll

import jakarta.persistence.*
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

enum class PayrollRunStatus {
    DRAFT, REVIEW, APPROVED, LOCKED
}

@Entity
@Table(name = "statutory_rules")
class StatutoryRuleEntity(
    @Id
    val id: UUID = UUID.randomUUID(),
    @Column(name = "company_id", nullable = false)
    val companyId: UUID,
    @Column(name = "rule_code", nullable = false)
    val ruleCode: String,
    @Column(name = "state_name")
    val stateName: String? = null,
    @Column(name = "effective_from", nullable = false)
    val effectiveFrom: LocalDate,
    @Column(name = "effective_to")
    val effectiveTo: LocalDate? = null,
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "config_json", columnDefinition = "jsonb", nullable = false)
    val configJson: Map<String, Any?>,
    val notes: String? = null
)

@Entity
@Table(name = "employee_salary_components")
class EmployeeSalaryComponentEntity(
    @Id
    val id: UUID = UUID.randomUUID(),
    @Column(name = "company_id", nullable = false)
    val companyId: UUID,
    @Column(name = "employee_id", nullable = false)
    val employeeId: UUID,
    @Column(name = "effective_from", nullable = false)
    val effectiveFrom: LocalDate,
    @Column(name = "effective_to")
    var effectiveTo: LocalDate? = null,
    @Column(name = "monthly_basic", nullable = false)
    var monthlyBasic: BigDecimal,
    @Column(name = "monthly_hra", nullable = false)
    var monthlyHra: BigDecimal = BigDecimal.ZERO,
    @Column(name = "monthly_special_allowance", nullable = false)
    var monthlySpecialAllowance: BigDecimal = BigDecimal.ZERO,
    @Column(name = "monthly_other_allowance", nullable = false)
    var monthlyOtherAllowance: BigDecimal = BigDecimal.ZERO,
    @Column(name = "pf_applicable", nullable = false)
    var pfApplicable: Boolean = true,
    @Column(name = "esi_applicable", nullable = false)
    var esiApplicable: Boolean = false,
    @Column(name = "pt_applicable", nullable = false)
    var ptApplicable: Boolean = true,
    @Column(name = "monthly_tds_override", nullable = false)
    var monthlyTdsOverride: BigDecimal = BigDecimal.ZERO,
    @Column(name = "created_at", nullable = false)
    val createdAt: Instant = Instant.now()
)

@Entity
@Table(name = "payroll_runs")
class PayrollRunEntity(
    @Id
    val id: UUID = UUID.randomUUID(),
    @Column(name = "company_id", nullable = false)
    val companyId: UUID,
    @Column(nullable = false)
    val year: Int,
    @Column(nullable = false)
    val month: Short,
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    var status: PayrollRunStatus = PayrollRunStatus.DRAFT,
    @Column(name = "total_gross", nullable = false)
    var totalGross: BigDecimal = BigDecimal.ZERO,
    @Column(name = "total_deductions", nullable = false)
    var totalDeductions: BigDecimal = BigDecimal.ZERO,
    @Column(name = "total_net", nullable = false)
    var totalNet: BigDecimal = BigDecimal.ZERO,
    @Column(name = "created_by_user_id")
    val createdByUserId: UUID? = null,
    @Column(name = "approved_by_user_id")
    var approvedByUserId: UUID? = null,
    @Column(name = "locked_at")
    var lockedAt: Instant? = null,
    @Column(name = "created_at", nullable = false)
    val createdAt: Instant = Instant.now(),
    @Column(name = "updated_at", nullable = false)
    var updatedAt: Instant = Instant.now()
)

@Entity
@Table(name = "payroll_entries")
class PayrollEntryEntity(
    @Id
    val id: UUID = UUID.randomUUID(),
    @Column(name = "payroll_run_id", nullable = false)
    val payrollRunId: UUID,
    @Column(name = "employee_id", nullable = false)
    val employeeId: UUID,
    @Column(name = "payable_days", nullable = false)
    val payableDays: BigDecimal,
    @Column(name = "lop_days", nullable = false)
    val lopDays: BigDecimal,
    @Column(name = "overtime_minutes", nullable = false)
    val overtimeMinutes: Int = 0,
    @Column(name = "basic_earned", nullable = false)
    val basicEarned: BigDecimal,
    @Column(name = "hra_earned", nullable = false)
    val hraEarned: BigDecimal,
    @Column(name = "allowances_earned", nullable = false)
    val allowancesEarned: BigDecimal,
    @Column(name = "overtime_pay", nullable = false)
    val overtimePay: BigDecimal = BigDecimal.ZERO,
    @Column(name = "gross_earned", nullable = false)
    val grossEarned: BigDecimal,
    @Column(name = "pf_employee", nullable = false)
    val pfEmployee: BigDecimal = BigDecimal.ZERO,
    @Column(name = "pf_employer", nullable = false)
    val pfEmployer: BigDecimal = BigDecimal.ZERO,
    @Column(name = "esi_employee", nullable = false)
    val esiEmployee: BigDecimal = BigDecimal.ZERO,
    @Column(name = "professional_tax", nullable = false)
    val professionalTax: BigDecimal = BigDecimal.ZERO,
    @Column(nullable = false)
    val tds: BigDecimal = BigDecimal.ZERO,
    @Column(name = "lop_deduction", nullable = false)
    val lopDeduction: BigDecimal = BigDecimal.ZERO,
    @Column(name = "total_deductions", nullable = false)
    val totalDeductions: BigDecimal,
    @Column(name = "net_pay", nullable = false)
    val netPay: BigDecimal
)

@Entity
@Table(name = "payslips")
class PayslipEntity(
    @Id
    val id: UUID = UUID.randomUUID(),
    @Column(name = "payroll_entry_id", nullable = false, unique = true)
    val payrollEntryId: UUID,
    @Column(name = "employee_id", nullable = false)
    val employeeId: UUID,
    @Column(nullable = false)
    val year: Int,
    @Column(nullable = false)
    val month: Short,
    @Column(name = "payslip_number", nullable = false, unique = true)
    val payslipNumber: String,
    @Column(name = "published_at", nullable = false)
    val publishedAt: Instant = Instant.now()
)

