package com.company.hrms.shift

import com.company.hrms.audit.AuditService
import com.company.hrms.common.ConflictException
import com.company.hrms.common.NotFoundException
import com.company.hrms.common.UnprocessableException
import com.company.hrms.employee.EmployeeRepository
import com.company.hrms.identity.UserPrincipal
import com.company.hrms.organization.CompanyRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

data class CreateShiftRequest(
    val code: String,
    val name: String,
    val shiftType: ShiftType,
    val startTime: LocalTime,
    val endTime: LocalTime,
    val checkInWindowStart: LocalTime,
    val checkInWindowEnd: LocalTime,
    val requiredNetMinutes: Int = 540,
    val paidLunchMinutes: Int = 60,
    val punchWindowStartOffsetMin: Int = -120,
    val punchWindowEndOffsetMin: Int = 240,
    val weeklyOffDays: String = "SATURDAY,SUNDAY",
    val isNightShift: Boolean = false
)

data class ShiftCreationResponse(
    val shift: ShiftEntity,
    val complianceWarnings: List<String>
)

data class AssignShiftRequest(
    val shiftId: UUID,
    val targetType: AssignmentTargetType,
    val employeeId: UUID? = null,
    val departmentId: UUID? = null,
    val effectiveFrom: LocalDate,
    val effectiveTo: LocalDate? = null
)

@Service
class ShiftService(
    private val shiftRepository: ShiftRepository,
    private val assignmentRepository: ShiftAssignmentRepository,
    private val employeeRepository: EmployeeRepository,
    private val companyRepository: CompanyRepository,
    private val auditService: AuditService,
    private val clock: Clock
) {
    companion object {
        // VERIFY with labour counsel: India Labour Codes / Maharashtra Shops & Establishments limits
        private const val STATUTORY_DAILY_WORK_MINUTES_LIMIT = 540 // 9h actual work
        private const val STATUTORY_WEEKLY_WORK_MINUTES_LIMIT = 2880 // 48h/week
    }

    @Transactional(readOnly = true)
    fun listShifts(): List<ShiftEntity> = shiftRepository.findByIsActiveTrueOrderByCodeAsc()

    @Transactional
    fun createShift(req: CreateShiftRequest, actor: UserPrincipal): ShiftCreationResponse {
        val company = companyRepository.findAll().firstOrNull()
            ?: throw NotFoundException("COMPANY_NOT_FOUND", "Company not configured")
        val code = req.code.trim().uppercase()
        if (shiftRepository.findByCompanyIdAndCode(company.id, code) != null) {
            throw ConflictException("DUPLICATE_SHIFT_CODE", "Shift code $code already exists")
        }

        val now = Instant.now(clock)
        val saved = shiftRepository.save(
            ShiftEntity(
                companyId = company.id,
                code = code,
                name = req.name.trim(),
                shiftType = req.shiftType,
                startTime = req.startTime,
                endTime = req.endTime,
                checkInWindowStart = req.checkInWindowStart,
                checkInWindowEnd = req.checkInWindowEnd,
                requiredNetMinutes = req.requiredNetMinutes,
                paidLunchMinutes = req.paidLunchMinutes,
                punchWindowStartOffsetMin = req.punchWindowStartOffsetMin,
                punchWindowEndOffsetMin = req.punchWindowEndOffsetMin,
                weeklyOffDays = req.weeklyOffDays.trim().uppercase(),
                isNightShift = req.isNightShift,
                createdAt = now,
                updatedAt = now
            )
        )

        val warnings = evaluateStatutoryLimits(saved)

        auditService.record(
            actorUserId = actor.userId,
            actorEmail = actor.email,
            action = "SHIFT_CREATED",
            module = "SHIFT",
            entityType = "SHIFT",
            entityId = saved.id.toString(),
            metadata = mapOf("code" to saved.code, "warnings" to warnings)
        )

        return ShiftCreationResponse(saved, warnings)
    }

    @Transactional
    fun assignShift(req: AssignShiftRequest, actor: UserPrincipal): ShiftAssignmentEntity {
        val company = companyRepository.findAll().firstOrNull()
            ?: throw NotFoundException("COMPANY_NOT_FOUND", "Company not configured")
        shiftRepository.findById(req.shiftId)
            .orElseThrow { NotFoundException("SHIFT_NOT_FOUND", "Shift not found") }

        if (req.effectiveTo != null && req.effectiveTo.isBefore(req.effectiveFrom)) {
            throw UnprocessableException("INVALID_DATE_RANGE", "effectiveTo cannot be before effectiveFrom")
        }
        if (req.targetType == AssignmentTargetType.EMPLOYEE && req.employeeId == null) {
            throw UnprocessableException("EMPLOYEE_REQUIRED", "employeeId is required for EMPLOYEE assignment")
        }
        if (req.targetType == AssignmentTargetType.DEPARTMENT && req.departmentId == null) {
            throw UnprocessableException("DEPARTMENT_REQUIRED", "departmentId is required for DEPARTMENT assignment")
        }

        val saved = assignmentRepository.save(
            ShiftAssignmentEntity(
                companyId = company.id,
                shiftId = req.shiftId,
                targetType = req.targetType,
                employeeId = req.employeeId,
                departmentId = req.departmentId,
                effectiveFrom = req.effectiveFrom,
                effectiveTo = req.effectiveTo,
                assignedByUserId = actor.userId,
                createdAt = Instant.now(clock)
            )
        )

        auditService.record(
            actorUserId = actor.userId,
            actorEmail = actor.email,
            action = "SHIFT_ASSIGNED",
            module = "SHIFT",
            entityType = "SHIFT_ASSIGNMENT",
            entityId = saved.id.toString(),
            metadata = mapOf(
                "targetType" to req.targetType.name,
                "effectiveFrom" to req.effectiveFrom.toString()
            )
        )

        return saved
    }

    @Transactional(readOnly = true)
    fun resolveShiftForEmployee(employeeId: UUID, date: LocalDate): ShiftEntity {
        val emp = employeeRepository.findById(employeeId)
            .orElseThrow { NotFoundException("EMPLOYEE_NOT_FOUND", "Employee not found") }

        val empAssign = assignmentRepository.findActiveForEmployee(employeeId, date).firstOrNull()
        if (empAssign != null) {
            return shiftRepository.findById(empAssign.shiftId).orElseThrow()
        }

        val deptAssign = assignmentRepository.findActiveForDepartment(emp.departmentId, date).firstOrNull()
        if (deptAssign != null) {
            return shiftRepository.findById(deptAssign.shiftId).orElseThrow()
        }

        return shiftRepository.findByCompanyIdAndCode(emp.companyId, "FLEX-9H")
            ?: shiftRepository.findByIsActiveTrueOrderByCodeAsc().firstOrNull()
            ?: throw NotFoundException("SHIFT_NOT_FOUND", "No active default shift found")
    }

    fun evaluateStatutoryLimits(shift: ShiftEntity): List<String> {
        val warnings = mutableListOf<String>()
        val actualWorkMinutes = (shift.requiredNetMinutes - shift.paidLunchMinutes).coerceAtLeast(0)
        if (actualWorkMinutes > STATUTORY_DAILY_WORK_MINUTES_LIMIT) {
            warnings.add(
                "VERIFY: Daily actual work (${actualWorkMinutes}m) exceeds 9h (${STATUTORY_DAILY_WORK_MINUTES_LIMIT}m) statutory guideline."
            )
        }
        val offDaysCount = shift.weeklyOffDays.split(",").count { it.isNotBlank() }
        val workingDaysPerWeek = (7 - offDaysCount).coerceIn(1, 7)
        val weeklyWorkMinutes = actualWorkMinutes * workingDaysPerWeek
        if (weeklyWorkMinutes > STATUTORY_WEEKLY_WORK_MINUTES_LIMIT) {
            warnings.add(
                "VERIFY: Weekly actual work (${weeklyWorkMinutes}m across $workingDaysPerWeek days) exceeds 48h (${STATUTORY_WEEKLY_WORK_MINUTES_LIMIT}m) statutory limit."
            )
        }
        return warnings
    }
}

