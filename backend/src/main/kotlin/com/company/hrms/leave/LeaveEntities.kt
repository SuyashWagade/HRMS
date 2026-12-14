package com.company.hrms.leave

import jakarta.persistence.*
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

enum class LeaveTxnType {
    OPENING, ACCRUAL, DEBIT, REVERSAL, CARRY_FORWARD, EXPIRY, ADJUSTMENT, ENCASHMENT
}

enum class LeaveRequestStatus {
    PENDING, APPROVED, REJECTED, CANCELLED
}

enum class HalfDaySession {
    FIRST_HALF, SECOND_HALF
}

@Entity
@Table(name = "leave_types")
class LeaveTypeEntity(
    @Id
    val id: UUID = UUID.randomUUID(),
    @Column(name = "company_id", nullable = false)
    val companyId: UUID,
    @Column(nullable = false)
    val code: String,
    @Column(nullable = false)
    var name: String,
    @Column(name = "is_paid", nullable = false)
    var isPaid: Boolean = true,
    @Column(name = "is_system", nullable = false)
    val isSystem: Boolean = false,
    @Column(name = "is_active", nullable = false)
    var isActive: Boolean = true,
    @Column(name = "created_at", nullable = false)
    val createdAt: Instant = Instant.now()
)

@Entity
@Table(name = "leave_policies")
class LeavePolicyEntity(
    @Id
    val id: UUID = UUID.randomUUID(),
    @Column(name = "company_id", nullable = false)
    val companyId: UUID,
    @Column(name = "leave_type_id", nullable = false)
    val leaveTypeId: UUID,
    @Column(name = "leave_year_start_month", nullable = false)
    val leaveYearStartMonth: Short = 4,
    @Column(name = "annual_allocation", nullable = false)
    var annualAllocation: BigDecimal = BigDecimal.ZERO,
    @Column(name = "monthly_accrual", nullable = false)
    var monthlyAccrual: BigDecimal = BigDecimal.ZERO,
    @Column(name = "max_carry_forward", nullable = false)
    var maxCarryForward: BigDecimal = BigDecimal.ZERO,
    @Column(name = "carry_forward_expiry_months")
    var carryForwardExpiryMonths: Int? = null,
    @Column(name = "max_consecutive_days")
    var maxConsecutiveDays: Int? = null,
    @Column(name = "min_notice_days", nullable = false)
    var minNoticeDays: Int = 0,
    @Column(name = "allow_during_probation", nullable = false)
    var allowDuringProbation: Boolean = false,
    @Column(name = "allow_during_notice_period", nullable = false)
    var allowDuringNoticePeriod: Boolean = false,
    @Column(name = "allow_half_day", nullable = false)
    var allowHalfDay: Boolean = true,
    @Column(name = "sandwich_rule_enabled", nullable = false)
    var sandwichRuleEnabled: Boolean = false,
    @Column(name = "allow_encashment", nullable = false)
    var allowEncashment: Boolean = false,
    @Column(name = "allow_negative_balance", nullable = false)
    var allowNegativeBalance: Boolean = false,
    @Column(name = "effective_from", nullable = false)
    var effectiveFrom: LocalDate = LocalDate.of(2026, 4, 1),
    @Column(name = "effective_to")
    var effectiveTo: LocalDate? = null,
    @Column(name = "is_active", nullable = false)
    var isActive: Boolean = true
)

@Entity
@Table(name = "employee_leave_balances")
class EmployeeLeaveBalanceEntity(
    @Id
    val id: UUID = UUID.randomUUID(),
    @Column(name = "company_id", nullable = false)
    val companyId: UUID,
    @Column(name = "employee_id", nullable = false)
    val employeeId: UUID,
    @Column(name = "leave_type_id", nullable = false)
    val leaveTypeId: UUID,
    @Column(name = "leave_year", nullable = false)
    val leaveYear: Int,
    @Column(name = "opening_days", nullable = false)
    var openingDays: BigDecimal = BigDecimal.ZERO,
    @Column(name = "accrued_days", nullable = false)
    var accruedDays: BigDecimal = BigDecimal.ZERO,
    @Column(name = "carried_forward_days", nullable = false)
    var carriedForwardDays: BigDecimal = BigDecimal.ZERO,
    @Column(name = "used_days", nullable = false)
    var usedDays: BigDecimal = BigDecimal.ZERO,
    @Column(name = "reserved_days", nullable = false)
    var reservedDays: BigDecimal = BigDecimal.ZERO,
    @Column(name = "adjusted_days", nullable = false)
    var adjustedDays: BigDecimal = BigDecimal.ZERO,
    @Column(name = "available_days", nullable = false)
    var availableDays: BigDecimal = BigDecimal.ZERO,
    @Column(name = "updated_at", nullable = false)
    var updatedAt: Instant = Instant.now()
)

@Entity
@Table(name = "leave_transactions")
class LeaveTransactionEntity(
    @Id
    val id: UUID = UUID.randomUUID(),
    @Column(name = "company_id", nullable = false)
    val companyId: UUID,
    @Column(name = "employee_id", nullable = false)
    val employeeId: UUID,
    @Column(name = "leave_type_id", nullable = false)
    val leaveTypeId: UUID,
    @Column(name = "leave_year", nullable = false)
    val leaveYear: Int,
    @Enumerated(EnumType.STRING)
    @Column(name = "txn_type", nullable = false)
    val txnType: LeaveTxnType,
    @Column(nullable = false)
    val days: BigDecimal,
    @Column(name = "reference_id")
    val referenceId: UUID? = null,
    val remarks: String? = null,
    @Column(name = "created_by_user_id")
    val createdByUserId: UUID? = null,
    @Column(name = "created_at", nullable = false)
    val createdAt: Instant = Instant.now()
)

@Entity
@Table(name = "leave_requests")
class LeaveRequestEntity(
    @Id
    val id: UUID = UUID.randomUUID(),
    @Column(name = "company_id", nullable = false)
    val companyId: UUID,
    @Column(name = "employee_id", nullable = false)
    val employeeId: UUID,
    @Column(name = "leave_type_id", nullable = false)
    val leaveTypeId: UUID,
    @Column(name = "leave_year", nullable = false)
    val leaveYear: Int,
    @Column(name = "start_date", nullable = false)
    val startDate: LocalDate,
    @Column(name = "end_date", nullable = false)
    val endDate: LocalDate,
    @Column(name = "is_half_day", nullable = false)
    val isHalfDay: Boolean = false,
    @Enumerated(EnumType.STRING)
    @Column(name = "half_day_session")
    val halfDaySession: HalfDaySession? = null,
    @Column(name = "total_days", nullable = false)
    val totalDays: BigDecimal,
    @Column(nullable = false)
    val reason: String,
    @Column(name = "attachment_key")
    val attachmentKey: String? = null,
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    var status: LeaveRequestStatus = LeaveRequestStatus.PENDING,
    @Column(name = "created_at", nullable = false)
    val createdAt: Instant = Instant.now(),
    @Column(name = "updated_at", nullable = false)
    var updatedAt: Instant = Instant.now()
)

