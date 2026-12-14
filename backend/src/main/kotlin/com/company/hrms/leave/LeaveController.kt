package com.company.hrms.leave

import com.company.hrms.common.UnprocessableException
import com.company.hrms.identity.PermissionChecker
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.*
import java.time.Clock
import java.time.LocalDate
import java.util.UUID

data class DecideLeaveRequest(
    val approved: Boolean,
    val comment: String? = null
)

@RestController
@RequestMapping("/api/v1/leave")
class LeaveController(
    private val leaveService: LeaveService,
    private val leaveTypeRepository: LeaveTypeRepository,
    private val leavePolicyRepository: LeavePolicyRepository,
    private val requestRepository: LeaveRequestRepository,
    private val transactionRepository: LeaveTransactionRepository,
    private val permissionChecker: PermissionChecker,
    private val clock: Clock
) {
    @GetMapping("/types")
    fun listTypes(): List<LeaveTypeEntity> {
        permissionChecker.requirePermission("LEAVE_READ")
        return leaveTypeRepository.findByIsActiveTrueOrderByCodeAsc()
    }

    @GetMapping("/policies")
    fun listPolicies(): List<LeavePolicyEntity> {
        permissionChecker.requirePermission("LEAVE_READ")
        return leavePolicyRepository.findByIsActiveTrue()
    }

    @GetMapping("/my/balances")
    fun myBalances(@RequestParam(required = false) leaveYear: Int?): List<EmployeeLeaveBalanceEntity> {
        permissionChecker.requirePermission("LEAVE_READ")
        val actor = permissionChecker.currentPrincipal()
        val empId = actor.employeeId
            ?: throw UnprocessableException("NO_EMPLOYEE_PROFILE", "User has no employee profile")
        val year = leaveYear ?: leaveService.leaveYearFor(LocalDate.now(clock))
        return leaveService.getBalances(empId, year)
    }

    @GetMapping("/my/requests")
    fun myRequests(): List<LeaveRequestEntity> {
        permissionChecker.requirePermission("LEAVE_READ")
        val actor = permissionChecker.currentPrincipal()
        val empId = actor.employeeId
            ?: throw UnprocessableException("NO_EMPLOYEE_PROFILE", "User has no employee profile")
        return requestRepository.findByEmployeeIdOrderByCreatedAtDesc(empId)
    }

    @GetMapping("/my/ledger")
    fun myLedger(@RequestParam(required = false) leaveYear: Int?): List<LeaveTransactionEntity> {
        permissionChecker.requirePermission("LEAVE_READ")
        val actor = permissionChecker.currentPrincipal()
        val empId = actor.employeeId
            ?: throw UnprocessableException("NO_EMPLOYEE_PROFILE", "User has no employee profile")
        val year = leaveYear ?: leaveService.leaveYearFor(LocalDate.now(clock))
        return transactionRepository.findByEmployeeIdAndLeaveYearOrderByCreatedAtDesc(empId, year)
    }

    @PostMapping("/requests")
    @ResponseStatus(HttpStatus.CREATED)
    fun apply(@Valid @RequestBody req: ApplyLeaveRequest): LeaveRequestEntity {
        permissionChecker.requirePermission("LEAVE_APPLY")
        return leaveService.applyLeave(req, permissionChecker.currentPrincipal())
    }

    @PostMapping("/requests/{id}/decide")
    fun decide(@PathVariable id: UUID, @Valid @RequestBody req: DecideLeaveRequest): LeaveRequestEntity {
        permissionChecker.requirePermission("APPROVAL_ACT")
        return leaveService.decideLeave(id, permissionChecker.currentPrincipal(), req.approved, req.comment)
    }

    @PostMapping("/requests/{id}/cancel")
    fun cancel(@PathVariable id: UUID): LeaveRequestEntity {
        permissionChecker.requirePermission("LEAVE_APPLY")
        return leaveService.cancelLeave(id, permissionChecker.currentPrincipal())
    }

    @PostMapping("/adjustments")
    fun adjust(@Valid @RequestBody req: LeaveAdjustmentRequest): EmployeeLeaveBalanceEntity {
        permissionChecker.requirePermission("LEAVE_ADJUST")
        return leaveService.adjustLedger(req, permissionChecker.currentPrincipal())
    }

    @PostMapping("/accruals/run")
    fun runAccrual(@RequestParam leaveYear: Int): Map<String, Int> {
        permissionChecker.requirePermission("LEAVE_ADJUST")
        val processed = leaveService.runMonthlyAccrual(leaveYear, permissionChecker.currentPrincipal())
        return mapOf("processed" to processed)
    }
}

