package com.company.hrms.leave

import com.company.hrms.approval.ApprovalService
import com.company.hrms.approval.RequestType
import com.company.hrms.audit.AuditService
import com.company.hrms.common.*
import com.company.hrms.employee.EmployeeRepository
import com.company.hrms.employee.EmployeeStatus
import com.company.hrms.identity.UserPrincipal
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.UUID

data class ApplyLeaveRequest(
    val leaveTypeId: UUID,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val isHalfDay: Boolean = false,
    val halfDaySession: HalfDaySession? = null,
    val reason: String,
    val attachmentKey: String? = null
)

data class LeaveAdjustmentRequest(
    val employeeId: UUID,
    val leaveTypeId: UUID,
    val leaveYear: Int,
    val txnType: LeaveTxnType,
    val days: BigDecimal,
    val remarks: String
)

@Service
class LeaveService(
    private val leaveTypeRepository: LeaveTypeRepository,
    private val leavePolicyRepository: LeavePolicyRepository,
    private val balanceRepository: EmployeeLeaveBalanceRepository,
    private val transactionRepository: LeaveTransactionRepository,
    private val requestRepository: LeaveRequestRepository,
    private val employeeRepository: EmployeeRepository,
    private val approvalService: ApprovalService,
    private val auditService: AuditService,
    private val clock: Clock
) {

    fun leaveYearFor(date: LocalDate): Int =
        if (date.monthValue >= 4) date.year else date.year - 1

    @Transactional(readOnly = true)
    fun getBalances(employeeId: UUID, leaveYear: Int): List<EmployeeLeaveBalanceEntity> =
        balanceRepository.findByEmployeeIdAndLeaveYearOrderByLeaveTypeIdAsc(employeeId, leaveYear)

    @Transactional
    fun applyLeave(req: ApplyLeaveRequest, actor: UserPrincipal): LeaveRequestEntity {
        val employeeId = actor.employeeId
            ?: throw UnprocessableException("NO_EMPLOYEE_PROFILE", "User has no employee profile")
        val emp = employeeRepository.findById(employeeId)
            .orElseThrow { NotFoundException("EMPLOYEE_NOT_FOUND", "Employee not found") }

        if (req.endDate.isBefore(req.startDate)) {
            throw UnprocessableException("INVALID_DATE_RANGE", "endDate cannot be before startDate")
        }
        if (req.isHalfDay && req.startDate != req.endDate) {
            throw UnprocessableException("HALF_DAY_SINGLE_DATE", "Half-day leave must be on a single date")
        }

        val leaveType = leaveTypeRepository.findById(req.leaveTypeId)
            .orElseThrow { NotFoundException("LEAVE_TYPE_NOT_FOUND", "Leave type not found") }
        val policy = leavePolicyRepository.findFirstByLeaveTypeIdAndIsActiveTrueOrderByEffectiveFromDesc(leaveType.id)
            ?: throw NotFoundException("LEAVE_POLICY_NOT_FOUND", "No active policy for ${leaveType.code}")

        if (req.isHalfDay && !policy.allowHalfDay) {
            throw UnprocessableException("HALF_DAY_NOT_ALLOWED", "Half-day not allowed for ${leaveType.code}")
        }
        if (emp.status == EmployeeStatus.PROBATION && !policy.allowDuringProbation) {
            throw UnprocessableException("PROBATION_RESTRICTION", "${leaveType.code} is not allowed during probation")
        }
        if (emp.status == EmployeeStatus.NOTICE_PERIOD && !policy.allowDuringNoticePeriod) {
            throw UnprocessableException("NOTICE_RESTRICTION", "${leaveType.code} is not allowed during notice period")
        }

        val today = LocalDate.now(clock)
        if (policy.minNoticeDays > 0 && ChronoUnit.DAYS.between(today, req.startDate) < policy.minNoticeDays) {
            throw UnprocessableException("NOTICE_DAYS_REQUIRED", "Requires at least ${policy.minNoticeDays} days advance notice")
        }

        val totalDays = calculateLeaveDays(req.startDate, req.endDate, req.isHalfDay, policy.sandwichRuleEnabled)
        if (totalDays <= BigDecimal.ZERO) {
            throw UnprocessableException("ZERO_LEAVE_DAYS", "Selected dates contain no countable working days")
        }
        if (policy.maxConsecutiveDays != null && totalDays > BigDecimal(policy.maxConsecutiveDays!!)) {
            throw UnprocessableException("MAX_CONSECUTIVE_EXCEEDED", "Exceeds max consecutive days (${policy.maxConsecutiveDays})")
        }

        val leaveYear = leaveYearFor(req.startDate)
        val balance = getOrCreateLockedBalance(emp.companyId, emp.id, leaveType.id, leaveYear)

        if (requestRepository.existsOverlapping(emp.id, req.startDate, req.endDate)) {
            throw ConflictException("OVERLAPPING_LEAVE", "Leave dates overlap with an existing pending or approved request")
        }

        if (!policy.allowNegativeBalance && balance.availableDays < totalDays) {
            throw UnprocessableException(
                "INSUFFICIENT_LEAVE_BALANCE",
                "Insufficient ${leaveType.code} balance: available ${balance.availableDays}, requested $totalDays"
            )
        }

        val now = Instant.now(clock)
        balance.reservedDays = balance.reservedDays.add(totalDays)
        balance.availableDays = computeAvailable(balance)
        balance.updatedAt = now
        balanceRepository.save(balance)

        val saved = requestRepository.save(
            LeaveRequestEntity(
                companyId = emp.companyId,
                employeeId = emp.id,
                leaveTypeId = leaveType.id,
                leaveYear = leaveYear,
                startDate = req.startDate,
                endDate = req.endDate,
                isHalfDay = req.isHalfDay,
                halfDaySession = req.halfDaySession,
                totalDays = totalDays,
                reason = req.reason.trim(),
                attachmentKey = req.attachmentKey,
                status = LeaveRequestStatus.PENDING,
                createdAt = now,
                updatedAt = now
            )
        )

        approvalService.submitRequest(RequestType.LEAVE_REQUEST, saved.id, emp.id, actor.userId)
        return saved
    }

    @Transactional
    fun decideLeave(leaveRequestId: UUID, actor: UserPrincipal, approved: Boolean, comment: String?): LeaveRequestEntity {
        val req = requestRepository.findById(leaveRequestId)
            .orElseThrow { NotFoundException("LEAVE_REQUEST_NOT_FOUND", "Leave request not found") }
        if (req.status != LeaveRequestStatus.PENDING) {
            throw ConflictException("LEAVE_ALREADY_DECIDED", "Leave request is already ${req.status}")
        }

        val emp = employeeRepository.findById(req.employeeId).orElseThrow()
        val balance = getOrCreateLockedBalance(emp.companyId, emp.id, req.leaveTypeId, req.leaveYear)
        val now = Instant.now(clock)

        balance.reservedDays = (balance.reservedDays.subtract(req.totalDays)).max(BigDecimal.ZERO)

        if (approved) {
            req.status = LeaveRequestStatus.APPROVED
            balance.usedDays = balance.usedDays.add(req.totalDays)
            transactionRepository.save(
                LeaveTransactionEntity(
                    companyId = emp.companyId,
                    employeeId = emp.id,
                    leaveTypeId = req.leaveTypeId,
                    leaveYear = req.leaveYear,
                    txnType = LeaveTxnType.DEBIT,
                    days = req.totalDays.negate(),
                    referenceId = req.id,
                    remarks = "Leave approved (${req.startDate} to ${req.endDate})",
                    createdByUserId = actor.userId,
                    createdAt = now
                )
            )
        } else {
            req.status = LeaveRequestStatus.REJECTED
        }

        balance.availableDays = computeAvailable(balance)
        balance.updatedAt = now
        balanceRepository.save(balance)

        req.updatedAt = now
        return requestRepository.save(req)
    }

    @Transactional
    fun cancelLeave(leaveRequestId: UUID, actor: UserPrincipal): LeaveRequestEntity {
        val req = requestRepository.findById(leaveRequestId)
            .orElseThrow { NotFoundException("LEAVE_REQUEST_NOT_FOUND", "Leave request not found") }
        if (actor.employeeId != req.employeeId) {
            throw ForbiddenException("ONLY_APPLICANT_CAN_CANCEL", "Only the applicant can cancel their leave")
        }
        if (req.status != LeaveRequestStatus.PENDING && req.status != LeaveRequestStatus.APPROVED) {
            throw ConflictException("CANNOT_CANCEL_LEAVE", "Leave request in status ${req.status} cannot be cancelled")
        }

        val emp = employeeRepository.findById(req.employeeId).orElseThrow()
        val balance = getOrCreateLockedBalance(emp.companyId, emp.id, req.leaveTypeId, req.leaveYear)
        val now = Instant.now(clock)

        if (req.status == LeaveRequestStatus.PENDING) {
            balance.reservedDays = (balance.reservedDays.subtract(req.totalDays)).max(BigDecimal.ZERO)
        } else if (req.status == LeaveRequestStatus.APPROVED) {
            balance.usedDays = (balance.usedDays.subtract(req.totalDays)).max(BigDecimal.ZERO)
            transactionRepository.save(
                LeaveTransactionEntity(
                    companyId = emp.companyId,
                    employeeId = emp.id,
                    leaveTypeId = req.leaveTypeId,
                    leaveYear = req.leaveYear,
                    txnType = LeaveTxnType.REVERSAL,
                    days = req.totalDays,
                    referenceId = req.id,
                    remarks = "Approved leave cancelled",
                    createdByUserId = actor.userId,
                    createdAt = now
                )
            )
        }

        req.status = LeaveRequestStatus.CANCELLED
        req.updatedAt = now
        balance.availableDays = computeAvailable(balance)
        balance.updatedAt = now
        balanceRepository.save(balance)

        return requestRepository.save(req)
    }

    @Transactional
    fun adjustLedger(req: LeaveAdjustmentRequest, actor: UserPrincipal): EmployeeLeaveBalanceEntity {
        val emp = employeeRepository.findById(req.employeeId)
            .orElseThrow { NotFoundException("EMPLOYEE_NOT_FOUND", "Employee not found") }
        val balance = getOrCreateLockedBalance(emp.companyId, emp.id, req.leaveTypeId, req.leaveYear)
        val now = Instant.now(clock)

        transactionRepository.save(
            LeaveTransactionEntity(
                companyId = emp.companyId,
                employeeId = emp.id,
                leaveTypeId = req.leaveTypeId,
                leaveYear = req.leaveYear,
                txnType = req.txnType,
                days = req.days,
                remarks = req.remarks,
                createdByUserId = actor.userId,
                createdAt = now
            )
        )

        rebuildBalanceFromLedger(emp.companyId, emp.id, req.leaveTypeId, req.leaveYear)
        auditService.record(
            actorUserId = actor.userId,
            actorEmail = actor.email,
            action = "LEAVE_LEDGER_${req.txnType.name}",
            module = "LEAVE",
            entityType = "EMPLOYEE",
            entityId = emp.id.toString(),
            metadata = mapOf("days" to req.days, "leaveYear" to req.leaveYear)
        )
        return balanceRepository.findForUpdate(emp.id, req.leaveTypeId, req.leaveYear)!!
    }

    @Transactional
    fun runMonthlyAccrual(leaveYear: Int, actor: UserPrincipal): Int {
        val policies = leavePolicyRepository.findByIsActiveTrue().filter { it.monthlyAccrual > BigDecimal.ZERO }
        val employees = employeeRepository.findAll()
        var count = 0
        val now = Instant.now(clock)

        for (emp in employees) {
            for (policy in policies) {
                if (emp.status == EmployeeStatus.PROBATION && !policy.allowDuringProbation) continue
                if (emp.status in setOf(EmployeeStatus.RESIGNED, EmployeeStatus.TERMINATED, EmployeeStatus.INACTIVE)) continue

                getOrCreateLockedBalance(emp.companyId, emp.id, policy.leaveTypeId, leaveYear)
                transactionRepository.save(
                    LeaveTransactionEntity(
                        companyId = emp.companyId,
                        employeeId = emp.id,
                        leaveTypeId = policy.leaveTypeId,
                        leaveYear = leaveYear,
                        txnType = LeaveTxnType.ACCRUAL,
                        days = policy.monthlyAccrual,
                        remarks = "Monthly accrual",
                        createdByUserId = actor.userId,
                        createdAt = now
                    )
                )
                rebuildBalanceFromLedger(emp.companyId, emp.id, policy.leaveTypeId, leaveYear)
                count++
            }
        }
        return count
    }

    @Transactional
    fun rebuildBalanceFromLedger(
        companyId: UUID,
        employeeId: UUID,
        leaveTypeId: UUID,
        leaveYear: Int
    ): EmployeeLeaveBalanceEntity {
        val balance = getOrCreateLockedBalance(companyId, employeeId, leaveTypeId, leaveYear)
        val txns = transactionRepository.findByEmployeeIdAndLeaveTypeIdAndLeaveYearOrderByCreatedAtAsc(
            employeeId, leaveTypeId, leaveYear
        )

        var opening = BigDecimal.ZERO
        var accrued = BigDecimal.ZERO
        var cf = BigDecimal.ZERO
        var used = BigDecimal.ZERO
        var adjusted = BigDecimal.ZERO

        for (t in txns) {
            when (t.txnType) {
                LeaveTxnType.OPENING -> opening = opening.add(t.days)
                LeaveTxnType.ACCRUAL -> accrued = accrued.add(t.days)
                LeaveTxnType.CARRY_FORWARD -> cf = cf.add(t.days)
                LeaveTxnType.DEBIT -> used = used.add(t.days.abs())
                LeaveTxnType.REVERSAL -> used = (used.subtract(t.days.abs())).max(BigDecimal.ZERO)
                LeaveTxnType.ADJUSTMENT, LeaveTxnType.EXPIRY, LeaveTxnType.ENCASHMENT -> adjusted = adjusted.add(t.days)
            }
        }

        balance.openingDays = opening
        balance.accruedDays = accrued
        balance.carriedForwardDays = cf
        balance.usedDays = used
        balance.adjustedDays = adjusted
        balance.availableDays = computeAvailable(balance)
        balance.updatedAt = Instant.now(clock)
        return balanceRepository.save(balance)
    }

    private fun getOrCreateLockedBalance(
        companyId: UUID,
        employeeId: UUID,
        leaveTypeId: UUID,
        leaveYear: Int
    ): EmployeeLeaveBalanceEntity {
        return balanceRepository.findForUpdate(employeeId, leaveTypeId, leaveYear)
            ?: balanceRepository.save(
                EmployeeLeaveBalanceEntity(
                    companyId = companyId,
                    employeeId = employeeId,
                    leaveTypeId = leaveTypeId,
                    leaveYear = leaveYear,
                    updatedAt = Instant.now(clock)
                )
            )
    }

    private fun computeAvailable(b: EmployeeLeaveBalanceEntity): BigDecimal =
        b.openingDays
            .add(b.accruedDays)
            .add(b.carriedForwardDays)
            .add(b.adjustedDays)
            .subtract(b.usedDays)
            .subtract(b.reservedDays)

    private fun calculateLeaveDays(
        startDate: LocalDate,
        endDate: LocalDate,
        isHalfDay: Boolean,
        sandwichRuleEnabled: Boolean
    ): BigDecimal {
        if (isHalfDay) return BigDecimal("0.5")
        var days = 0
        var cursor = startDate
        while (!cursor.isAfter(endDate)) {
            val isWeekend = cursor.dayOfWeek == DayOfWeek.SATURDAY || cursor.dayOfWeek == DayOfWeek.SUNDAY
            if (sandwichRuleEnabled || !isWeekend) {
                days++
            }
            cursor = cursor.plusDays(1)
        }
        return BigDecimal(days)
    }
}

