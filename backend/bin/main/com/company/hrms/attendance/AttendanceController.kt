package com.company.hrms.attendance

import com.company.hrms.common.NotFoundException
import com.company.hrms.common.UnprocessableException
import com.company.hrms.identity.PermissionChecker
import com.company.hrms.organization.BranchRepository
import com.company.hrms.organization.CompanyRepository
import com.company.hrms.employee.EmployeeRepository
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.*
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

data class DecideRegularizationRequest(
    val approved: Boolean,
    val comment: String? = null
)

data class CreateAttendancePolicyRequest(
    val name: String,
    val calculationMode: CalculationMode = CalculationMode.ACTUAL_INTERVALS,
    val overtimeThresholdMinutes: Int = 30,
    val allowLocationCapture: Boolean = false,
    val effectiveFrom: LocalDate
)

@RestController
@RequestMapping("/api/v1/attendance")
class AttendanceController(
    private val attendanceService: AttendanceService,
    private val policyRepository: AttendancePolicyRepository,
    private val employeeRepository: EmployeeRepository,
    private val branchRepository: BranchRepository,
    private val companyRepository: CompanyRepository,
    private val permissionChecker: PermissionChecker,
    private val clock: Clock
) {
    @PostMapping("/punches")
    fun punch(@Valid @RequestBody req: PunchRequest): DailySummaryResponse {
        permissionChecker.requirePermission("ATTENDANCE_PUNCH")
        return attendanceService.recordPunch(req, permissionChecker.currentPrincipal())
    }

    @GetMapping("/my/today")
    fun myToday(): DailySummaryResponse {
        permissionChecker.requirePermission("ATTENDANCE_READ")
        val actor = permissionChecker.currentPrincipal()
        val empId = actor.employeeId
            ?: throw UnprocessableException("NO_EMPLOYEE_PROFILE", "User is not linked to an employee profile")
        val emp = employeeRepository.findById(empId).orElseThrow()
        val branch = branchRepository.findById(emp.branchId).orElseThrow()
        val today = LocalDate.now(clock.withZone(ZoneId.of(branch.timezone)))
        return attendanceService.getDaySummary(empId, today)
    }

    @GetMapping("/my/history")
    fun myHistory(
        @RequestParam from: LocalDate,
        @RequestParam to: LocalDate
    ): List<AttendanceDailyEntity> {
        permissionChecker.requirePermission("ATTENDANCE_READ")
        val actor = permissionChecker.currentPrincipal()
        val empId = actor.employeeId
            ?: throw UnprocessableException("NO_EMPLOYEE_PROFILE", "User is not linked to an employee profile")
        return attendanceService.getMyHistory(empId, from, to)
    }

    @GetMapping("/team")
    fun teamDaily(@RequestParam date: LocalDate): List<AttendanceDailyEntity> =
        attendanceService.getScopedDaily(date)

    @PostMapping("/regularizations")
    @ResponseStatus(HttpStatus.CREATED)
    fun submitRegularization(@Valid @RequestBody req: RegularizationRequestDto): AttendanceRegularizationEntity {
        permissionChecker.requirePermission("ATTENDANCE_REGULARIZE")
        return attendanceService.submitRegularization(req, permissionChecker.currentPrincipal())
    }

    @PostMapping("/regularizations/{id}/decide")
    fun decideRegularization(
        @PathVariable id: UUID,
        @Valid @RequestBody req: DecideRegularizationRequest
    ): AttendanceDailyEntity? {
        permissionChecker.requirePermission("APPROVAL_ACT")
        return attendanceService.approveRegularization(id, permissionChecker.currentPrincipal(), req.approved, req.comment)
    }

    @GetMapping("/policies")
    fun listPolicies(): List<AttendancePolicyEntity> {
        permissionChecker.requirePermission("ATTENDANCE_READ")
        return policyRepository.findAll()
    }

    @PostMapping("/policies")
    @ResponseStatus(HttpStatus.CREATED)
    fun createPolicy(@Valid @RequestBody req: CreateAttendancePolicyRequest): AttendancePolicyEntity {
        permissionChecker.requirePermission("ATTENDANCE_POLICY_WRITE")
        val company = companyRepository.findAll().firstOrNull()
            ?: throw NotFoundException("COMPANY_NOT_FOUND", "Company not configured")
        return policyRepository.save(
            AttendancePolicyEntity(
                companyId = company.id,
                name = req.name.trim(),
                calculationMode = req.calculationMode,
                overtimeThresholdMinutes = req.overtimeThresholdMinutes,
                allowLocationCapture = req.allowLocationCapture,
                effectiveFrom = req.effectiveFrom,
                createdAt = Instant.now(clock)
            )
        )
    }
}

