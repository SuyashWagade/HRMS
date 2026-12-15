package com.company.hrms.payroll

import com.company.hrms.common.UnprocessableException
import com.company.hrms.identity.PermissionChecker
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.*
import java.util.UUID

data class GeneratePayrollRequest(
    val year: Int,
    val month: Short
)

data class TransitionPayrollRequest(
    val status: PayrollRunStatus
)

@RestController
@RequestMapping("/api/v1/payroll")
class PayrollController(
    private val payrollService: PayrollService,
    private val payrollRunRepository: PayrollRunRepository,
    private val payrollEntryRepository: PayrollEntryRepository,
    private val payslipRepository: PayslipRepository,
    private val permissionChecker: PermissionChecker
) {
    @PostMapping("/salary-components")
    @ResponseStatus(HttpStatus.CREATED)
    fun assignSalary(@Valid @RequestBody req: AssignSalaryRequest): EmployeeSalaryComponentEntity {
        permissionChecker.requirePermission("PAYROLL_WRITE")
        return payrollService.assignSalary(req, permissionChecker.currentPrincipal())
    }

    @GetMapping("/runs")
    fun listRuns(): List<PayrollRunEntity> {
        permissionChecker.requirePermission("PAYROLL_READ")
        return payrollRunRepository.findAllByOrderByYearDescMonthDesc()
    }

    @PostMapping("/runs/generate")
    fun generateRun(@Valid @RequestBody req: GeneratePayrollRequest): PayrollRunEntity {
        permissionChecker.requirePermission("PAYROLL_WRITE")
        return payrollService.generateOrRecalculateRun(req.year, req.month, permissionChecker.currentPrincipal())
    }

    @GetMapping("/runs/{runId}/entries")
    fun listEntries(@PathVariable runId: UUID): List<PayrollEntryEntity> {
        permissionChecker.requirePermission("PAYROLL_READ")
        return payrollEntryRepository.findByPayrollRunIdOrderByEmployeeIdAsc(runId)
    }

    @PostMapping("/runs/{runId}/transition")
    fun transition(@PathVariable runId: UUID, @Valid @RequestBody req: TransitionPayrollRequest): PayrollRunEntity {
        if (req.status == PayrollRunStatus.APPROVED || req.status == PayrollRunStatus.LOCKED) {
            permissionChecker.requirePermission("PAYROLL_LOCK")
        } else {
            permissionChecker.requirePermission("PAYROLL_WRITE")
        }
        return payrollService.transitionRun(runId, req.status, permissionChecker.currentPrincipal())
    }

    @GetMapping("/my/payslips")
    fun myPayslips(): List<PayslipEntity> {
        permissionChecker.requirePermission("PAYSLIP_READ")
        val actor = permissionChecker.currentPrincipal()
        val empId = actor.employeeId
            ?: throw UnprocessableException("NO_EMPLOYEE_PROFILE", "User has no employee profile")
        return payslipRepository.findByEmployeeIdOrderByYearDescMonthDesc(empId)
    }
}

