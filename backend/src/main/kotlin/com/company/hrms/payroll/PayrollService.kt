package com.company.hrms.payroll

import com.company.hrms.attendance.AttendanceDailyRepository
import com.company.hrms.attendance.AttendanceStatus
import com.company.hrms.audit.AuditService
import com.company.hrms.common.*
import com.company.hrms.employee.EmployeeRepository
import com.company.hrms.employee.EmployeeStatus
import com.company.hrms.identity.UserPrincipal
import com.company.hrms.identity.UserRepository
import com.company.hrms.notification.NotificationService
import com.company.hrms.organization.CompanyRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

data class AssignSalaryRequest(
    val employeeId: UUID,
    val effectiveFrom: LocalDate,
    val monthlyBasic: BigDecimal,
    val monthlyHra: BigDecimal = BigDecimal.ZERO,
    val monthlySpecialAllowance: BigDecimal = BigDecimal.ZERO,
    val monthlyOtherAllowance: BigDecimal = BigDecimal.ZERO,
    val pfApplicable: Boolean = true,
    val esiApplicable: Boolean = false,
    val ptApplicable: Boolean = true,
    val monthlyTdsOverride: BigDecimal = BigDecimal.ZERO
)

@Service
class PayrollService(
    private val statutoryRuleRepository: StatutoryRuleRepository,
    private val salaryComponentRepository: EmployeeSalaryComponentRepository,
    private val payrollRunRepository: PayrollRunRepository,
    private val payrollEntryRepository: PayrollEntryRepository,
    private val payslipRepository: PayslipRepository,
    private val employeeRepository: EmployeeRepository,
    private val dailyRepository: AttendanceDailyRepository,
    private val companyRepository: CompanyRepository,
    private val userRepository: UserRepository,
    private val notificationService: NotificationService,
    private val auditService: AuditService,
    private val clock: Clock
) {

    @Transactional
    fun assignSalary(req: AssignSalaryRequest, actor: UserPrincipal): EmployeeSalaryComponentEntity {
        val emp = employeeRepository.findById(req.employeeId)
            .orElseThrow { NotFoundException("EMPLOYEE_NOT_FOUND", "Employee not found") }
        val saved = salaryComponentRepository.save(
            EmployeeSalaryComponentEntity(
                companyId = emp.companyId,
                employeeId = emp.id,
                effectiveFrom = req.effectiveFrom,
                monthlyBasic = req.monthlyBasic.setScale(2, RoundingMode.HALF_UP),
                monthlyHra = req.monthlyHra.setScale(2, RoundingMode.HALF_UP),
                monthlySpecialAllowance = req.monthlySpecialAllowance.setScale(2, RoundingMode.HALF_UP),
                monthlyOtherAllowance = req.monthlyOtherAllowance.setScale(2, RoundingMode.HALF_UP),
                pfApplicable = req.pfApplicable,
                esiApplicable = req.esiApplicable,
                ptApplicable = req.ptApplicable,
                monthlyTdsOverride = req.monthlyTdsOverride.setScale(2, RoundingMode.HALF_UP),
                createdAt = Instant.now(clock)
            )
        )
        auditService.record(
            actorUserId = actor.userId,
            actorEmail = actor.email,
            action = "SALARY_ASSIGNED",
            module = "PAYROLL",
            entityType = "EMPLOYEE",
            entityId = emp.id.toString()
        )
        return saved
    }

    @Transactional
    fun generateOrRecalculateRun(year: Int, month: Short, actor: UserPrincipal): PayrollRunEntity {
        val company = companyRepository.findAll().firstOrNull()
            ?: throw NotFoundException("COMPANY_NOT_FOUND", "Company not configured")
        val ym = YearMonth.of(year, month.toInt())
        val startDate = ym.atDay(1)
        val endDate = ym.atEndOfMonth()
        val daysInMonth = BigDecimal(ym.lengthOfMonth())

        val existing = payrollRunRepository.findByCompanyIdAndYearAndMonth(company.id, year, month)
        if (existing != null && existing.status == PayrollRunStatus.LOCKED) {
            throw ConflictException("PAYROLL_LOCKED", "Payroll run for $year-$month is locked and immutable")
        }

        val now = Instant.now(clock)
        val run = existing ?: payrollRunRepository.save(
            PayrollRunEntity(
                companyId = company.id,
                year = year,
                month = month,
                status = PayrollRunStatus.DRAFT,
                createdByUserId = actor.userId,
                createdAt = now,
                updatedAt = now
            )
        )
        if (existing != null) {
            payrollEntryRepository.deleteByPayrollRunId(run.id)
        }

        val pfRule = statutoryRuleRepository.findEffectiveRule(company.id, "PF", endDate).firstOrNull()
        val esiRule = statutoryRuleRepository.findEffectiveRule(company.id, "ESI", endDate).firstOrNull()
        val ptRule = statutoryRuleRepository.findEffectiveRule(company.id, "PT_MH", endDate).firstOrNull()

        var sumGross = BigDecimal.ZERO
        var sumDed = BigDecimal.ZERO
        var sumNet = BigDecimal.ZERO

        val employees = employeeRepository.findAll().filter {
            it.status !in setOf(EmployeeStatus.RESIGNED, EmployeeStatus.TERMINATED, EmployeeStatus.INACTIVE)
        }

        for (emp in employees) {
            val comp = salaryComponentRepository.findEffectiveForEmployee(emp.id, endDate).firstOrNull()
                ?: continue

            val dailies = dailyRepository.findByEmployeeIdAndBusinessDateBetweenOrderByBusinessDateDesc(
                emp.id, startDate, endDate
            )
            var lopDays = BigDecimal.ZERO
            var otMinutes = 0
            for (d in dailies) {
                when (d.status) {
                    AttendanceStatus.ABSENT -> lopDays = lopDays.add(BigDecimal.ONE)
                    AttendanceStatus.HALF_DAY -> lopDays = lopDays.add(BigDecimal("0.5"))
                    else -> {}
                }
                if (d.overtimeApproved && d.overtimeMinutes > 0) {
                    otMinutes += d.overtimeMinutes
                }
            }

            val payableDays = (daysInMonth.subtract(lopDays)).max(BigDecimal.ZERO)
            val proration = payableDays.divide(daysInMonth, 6, RoundingMode.HALF_UP)

            val basicEarned = comp.monthlyBasic.multiply(proration).setScale(2, RoundingMode.HALF_UP)
            val hraEarned = comp.monthlyHra.multiply(proration).setScale(2, RoundingMode.HALF_UP)
            val allowEarned = comp.monthlySpecialAllowance.add(comp.monthlyOtherAllowance)
                .multiply(proration).setScale(2, RoundingMode.HALF_UP)

            val fullMonthlyGross = comp.monthlyBasic.add(comp.monthlyHra)
                .add(comp.monthlySpecialAllowance).add(comp.monthlyOtherAllowance)
            val hourlyRate = fullMonthlyGross.divide(daysInMonth.multiply(BigDecimal("8")), 4, RoundingMode.HALF_UP)
            val otPay = hourlyRate.multiply(BigDecimal(otMinutes))
                .divide(BigDecimal("60"), 2, RoundingMode.HALF_UP)

            val grossEarned = basicEarned.add(hraEarned).add(allowEarned).add(otPay).setScale(2, RoundingMode.HALF_UP)
            val lopDeduction = fullMonthlyGross.subtract(basicEarned.add(hraEarned).add(allowEarned))
                .max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP)

            val pfEmp = if (comp.pfApplicable && pfRule != null) {
                val ceiling = BigDecimal(pfRule.configJson["wageCeiling"].toString())
                val rate = BigDecimal(pfRule.configJson["employeeRate"].toString())
                basicEarned.min(ceiling).multiply(rate).setScale(2, RoundingMode.HALF_UP)
            } else BigDecimal.ZERO

            val pfEmployer = if (comp.pfApplicable && pfRule != null) {
                val ceiling = BigDecimal(pfRule.configJson["wageCeiling"].toString())
                val rate = BigDecimal(pfRule.configJson["employerRate"].toString())
                basicEarned.min(ceiling).multiply(rate).setScale(2, RoundingMode.HALF_UP)
            } else BigDecimal.ZERO

            val esiEmp = if (comp.esiApplicable && esiRule != null) {
                val ceiling = BigDecimal(esiRule.configJson["grossCeiling"].toString())
                val rate = BigDecimal(esiRule.configJson["employeeRate"].toString())
                if (grossEarned <= ceiling) grossEarned.multiply(rate).setScale(2, RoundingMode.HALF_UP) else BigDecimal.ZERO
            } else BigDecimal.ZERO

            val pt = if (comp.ptApplicable && ptRule != null) {
                computeProfessionalTax(ptRule, grossEarned, month.toInt())
            } else BigDecimal.ZERO

            val tds = comp.monthlyTdsOverride.setScale(2, RoundingMode.HALF_UP)
            val totalDed = pfEmp.add(esiEmp).add(pt).add(tds).setScale(2, RoundingMode.HALF_UP)
            val netPay = grossEarned.subtract(totalDed).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP)

            payrollEntryRepository.save(
                PayrollEntryEntity(
                    payrollRunId = run.id,
                    employeeId = emp.id,
                    payableDays = payableDays,
                    lopDays = lopDays,
                    overtimeMinutes = otMinutes,
                    basicEarned = basicEarned,
                    hraEarned = hraEarned,
                    allowancesEarned = allowEarned,
                    overtimePay = otPay,
                    grossEarned = grossEarned,
                    pfEmployee = pfEmp,
                    pfEmployer = pfEmployer,
                    esiEmployee = esiEmp,
                    professionalTax = pt,
                    tds = tds,
                    lopDeduction = lopDeduction,
                    totalDeductions = totalDed,
                    netPay = netPay
                )
            )

            sumGross = sumGross.add(grossEarned)
            sumDed = sumDed.add(totalDed)
            sumNet = sumNet.add(netPay)
        }

        run.totalGross = sumGross
        run.totalDeductions = sumDed
        run.totalNet = sumNet
        run.updatedAt = now
        return payrollRunRepository.save(run)
    }

    @Transactional
    fun transitionRun(runId: UUID, targetStatus: PayrollRunStatus, actor: UserPrincipal): PayrollRunEntity {
        val run = payrollRunRepository.findById(runId)
            .orElseThrow { NotFoundException("PAYROLL_RUN_NOT_FOUND", "Payroll run not found") }
        if (run.status == PayrollRunStatus.LOCKED) {
            throw ConflictException("PAYROLL_LOCKED", "Locked payroll run cannot be modified")
        }

        val now = Instant.now(clock)
        run.status = targetStatus
        if (targetStatus == PayrollRunStatus.APPROVED) {
            run.approvedByUserId = actor.userId
        }
        if (targetStatus == PayrollRunStatus.LOCKED) {
            run.lockedAt = now
            // Lock attendance days for that month
            val ym = YearMonth.of(run.year, run.month.toInt())
            val entries = payrollEntryRepository.findByPayrollRunIdOrderByEmployeeIdAsc(run.id)
            for (e in entries) {
                val dailies = dailyRepository.findByEmployeeIdAndBusinessDateBetweenOrderByBusinessDateDesc(
                    e.employeeId, ym.atDay(1), ym.atEndOfMonth()
                )
                dailies.forEach { it.isLocked = true }
                dailyRepository.saveAll(dailies)

                // Publish payslip
                payslipRepository.save(
                    PayslipEntity(
                        payrollEntryId = e.id,
                        employeeId = e.employeeId,
                        year = run.year,
                        month = run.month,
                        payslipNumber = "PS-${run.year}%02d-${e.employeeId.toString().take(6).uppercase()}".format(run.month),
                        publishedAt = now
                    )
                )

                userRepository.findByEmployeeId(e.employeeId)?.let { u ->
                    notificationService.enqueueInAppNotification(
                        targetUserId = u.id,
                        title = "Payslip Published (${run.year}-${"%02d".format(run.month)})",
                        body = "Your payslip for ${run.year}-${"%02d".format(run.month)} is now available.",
                        category = "PAYROLL",
                        entityType = "PAYSLIP",
                        entityId = e.id.toString()
                    )
                }
            }
        }
        run.updatedAt = now
        auditService.record(
            actorUserId = actor.userId,
            actorEmail = actor.email,
            action = "PAYROLL_STATUS_${targetStatus.name}",
            module = "PAYROLL",
            entityType = "PAYROLL_RUN",
            entityId = run.id.toString()
        )
        return payrollRunRepository.save(run)
    }

    private fun computeProfessionalTax(rule: StatutoryRuleEntity, gross: BigDecimal, month: Int): BigDecimal {
        @Suppress("UNCHECKED_CAST")
        val slabs = rule.configJson["slabs"] as? List<Map<String, Any?>> ?: return BigDecimal.ZERO
        for (slab in slabs) {
            val min = BigDecimal(slab["min"].toString())
            val max = BigDecimal(slab["max"].toString())
            if (gross >= min && gross <= max) {
                val amt = if (month == 2 && slab["februaryAmount"] != null) {
                    slab["februaryAmount"]
                } else {
                    slab["amount"]
                }
                return BigDecimal(amt.toString()).setScale(2, RoundingMode.HALF_UP)
            }
        }
        return BigDecimal.ZERO
    }
}

