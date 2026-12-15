package com.company.hrms.attendance

import com.company.hrms.approval.ApprovalService
import com.company.hrms.approval.RequestType
import com.company.hrms.common.*
import com.company.hrms.employee.EmployeeRepository
import com.company.hrms.identity.DataScope
import com.company.hrms.identity.PermissionChecker
import com.company.hrms.identity.UserPrincipal
import com.company.hrms.notification.NotificationService
import com.company.hrms.organization.BranchRepository
import com.company.hrms.shift.HolidayCalendarRepository
import com.company.hrms.shift.HolidayRepository
import com.company.hrms.shift.ShiftService
import com.company.hrms.leave.LeaveRequestRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.time.*
import java.util.UUID

data class PunchRequest(
    val clientEventId: UUID,
    val punchType: PunchType,
    val gapType: GapType? = null,
    val gapReason: String? = null,
    val deviceTime: Instant? = null,
    val isOffline: Boolean = false,
    val source: PunchSource = PunchSource.MOBILE,
    val latitude: BigDecimal? = null,
    val longitude: BigDecimal? = null
)

data class RegularizationRequestDto(
    val businessDate: LocalDate,
    val requestedInTime: Instant?,
    val requestedOutTime: Instant?,
    val reason: String
)

data class DailySummaryResponse(
    val daily: AttendanceDailyEntity,
    val punches: List<AttendancePunchEntity>,
    val breaks: List<AttendanceBreakEntity>
)

@Service
class AttendanceService(
    private val policyRepository: AttendancePolicyRepository,
    private val punchRepository: AttendancePunchRepository,
    private val dailyRepository: AttendanceDailyRepository,
    private val breakRepository: AttendanceBreakRepository,
    private val movementRepository: OutsideMovementRepository,
    private val regularizationRepository: AttendanceRegularizationRepository,
    private val attendanceAuditRepository: AttendanceAuditLogRepository,
    private val employeeRepository: EmployeeRepository,
    private val branchRepository: BranchRepository,
    private val holidayCalendarRepository: HolidayCalendarRepository,
    private val holidayRepository: HolidayRepository,
    private val shiftService: ShiftService,
    private val leaveRequestRepository: LeaveRequestRepository,
    private val approvalService: ApprovalService,
    private val notificationService: NotificationService,
    private val permissionChecker: PermissionChecker,
    private val calculator: AttendanceCalculator,
    private val clock: Clock
) {

    @Transactional
    fun recordPunch(req: PunchRequest, actor: UserPrincipal): DailySummaryResponse {
        val employeeId = actor.employeeId
            ?: throw UnprocessableException("NO_EMPLOYEE_PROFILE", "User is not linked to an employee profile")

        // Idempotency check
        val existingPunch = punchRepository.findByClientEventId(req.clientEventId)
        if (existingPunch != null) {
            return getDaySummary(existingPunch.employeeId, existingPunch.businessDate)
        }

        val emp = employeeRepository.findById(employeeId)
            .orElseThrow { NotFoundException("EMPLOYEE_NOT_FOUND", "Employee not found") }
        val branch = branchRepository.findById(emp.branchId)
            .orElseThrow { NotFoundException("BRANCH_NOT_FOUND", "Branch not found") }
        val zone = ZoneId.of(branch.timezone)

        val serverTime = Instant.now(clock)
        val businessDate = resolveBusinessDate(employeeId, serverTime, zone)

        val existingDaily = dailyRepository.findByEmployeeIdAndBusinessDate(employeeId, businessDate)
        if (existingDaily?.isLocked == true) {
            throw ConflictException("ATTENDANCE_LOCKED", "Attendance for $businessDate is locked")
        }

        val dayPunches = punchRepository.findByEmployeeIdAndBusinessDateOrderByServerTimeAsc(employeeId, businessDate)
        val lastPunch = dayPunches.lastOrNull()

        // Sequence validation
        if (req.punchType == PunchType.OUT && (lastPunch == null || lastPunch.punchType == PunchType.OUT)) {
            throw UnprocessableException("INVALID_PUNCH_SEQUENCE", "Cannot record OUT punch without an open IN punch")
        }
        if (req.punchType == PunchType.IN && lastPunch?.punchType == PunchType.IN) {
            throw UnprocessableException("INVALID_PUNCH_SEQUENCE", "Already checked IN; record an OUT punch first")
        }

        val policy = resolvePolicy(emp.companyId, businessDate)
        val savedPunch = punchRepository.save(
            AttendancePunchEntity(
                companyId = emp.companyId,
                employeeId = employeeId,
                businessDate = businessDate,
                punchType = req.punchType,
                serverTime = serverTime,
                deviceTime = req.deviceTime,
                isOffline = req.isOffline,
                clientEventId = req.clientEventId,
                source = req.source,
                latitude = if (policy.allowLocationCapture) req.latitude else null,
                longitude = if (policy.allowLocationCapture) req.longitude else null,
                createdAt = serverTime
            )
        )

        val daily = recalculateDay(employeeId, businessDate, actor.userId, "PUNCH_${req.punchType}")

        // If returning IN after an OUT, classify the gap
        if (req.punchType == PunchType.IN && lastPunch != null && lastPunch.punchType == PunchType.OUT) {
            val gapType = req.gapType ?: GapType.PERSONAL
            val durationMins = Duration.between(lastPunch.serverTime, savedPunch.serverTime).toMinutes().toInt().coerceAtLeast(0)
            val isMovement = gapType in setOf(GapType.OFFICIAL_WORK, GapType.CLIENT_VISIT, GapType.BANK_WORK, GapType.MEDICAL)

            breakRepository.save(
                AttendanceBreakEntity(
                    dailyId = daily.id,
                    employeeId = employeeId,
                    businessDate = businessDate,
                    outTime = lastPunch.serverTime,
                    inTime = savedPunch.serverTime,
                    durationMinutes = durationMins,
                    breakType = gapType,
                    isDeductible = gapType != GapType.LUNCH,
                    createdAt = serverTime
                )
            )

            if (isMovement) {
                val mvType = MovementType.valueOf(gapType.name)
                val mv = movementRepository.save(
                    OutsideMovementEntity(
                        companyId = emp.companyId,
                        employeeId = employeeId,
                        dailyId = daily.id,
                        businessDate = businessDate,
                        movementType = mvType,
                        outTime = lastPunch.serverTime,
                        inTime = savedPunch.serverTime,
                        durationMinutes = durationMins,
                        reason = req.gapReason?.ifBlank { gapType.name } ?: gapType.name,
                        createdAt = serverTime,
                        updatedAt = serverTime
                    )
                )
                approvalService.submitRequest(RequestType.OUTSIDE_MOVEMENT, mv.id, employeeId, actor.userId)
            }
            // Recalculate again with the newly recorded gap
            recalculateDay(employeeId, businessDate, actor.userId, "GAP_CLASSIFIED")
        }

        return getDaySummary(employeeId, businessDate)
    }

    @Transactional
    fun submitRegularization(req: RegularizationRequestDto, actor: UserPrincipal): AttendanceRegularizationEntity {
        val employeeId = actor.employeeId
            ?: throw UnprocessableException("NO_EMPLOYEE_PROFILE", "User is not linked to an employee profile")
        val emp = employeeRepository.findById(employeeId)
            .orElseThrow { NotFoundException("EMPLOYEE_NOT_FOUND", "Employee not found") }

        val existingDaily = dailyRepository.findByEmployeeIdAndBusinessDate(employeeId, req.businessDate)
        if (existingDaily?.isLocked == true) {
            throw ConflictException("ATTENDANCE_LOCKED", "Attendance for ${req.businessDate} is locked")
        }
        if (req.requestedInTime == null && req.requestedOutTime == null) {
            throw UnprocessableException("MISSING_TIME", "Provide requestedInTime or requestedOutTime")
        }

        val now = Instant.now(clock)
        val reg = regularizationRepository.save(
            AttendanceRegularizationEntity(
                companyId = emp.companyId,
                employeeId = employeeId,
                dailyId = existingDaily?.id,
                businessDate = req.businessDate,
                requestedInTime = req.requestedInTime,
                requestedOutTime = req.requestedOutTime,
                reason = req.reason.trim(),
                createdAt = now,
                updatedAt = now
            )
        )

        approvalService.submitRequest(RequestType.REGULARIZATION, reg.id, employeeId, actor.userId)
        return reg
    }

    @Transactional
    fun approveRegularization(regId: UUID, actor: UserPrincipal, approved: Boolean, comment: String?): AttendanceDailyEntity? {
        val reg = regularizationRepository.findById(regId)
            .orElseThrow { NotFoundException("REGULARIZATION_NOT_FOUND", "Regularization not found") }
        val now = Instant.now(clock)
        reg.approvalStatus = if (approved) RequestApprovalStatus.APPROVED else RequestApprovalStatus.REJECTED
        reg.updatedAt = now
        regularizationRepository.save(reg)

        if (!approved) return null

        val emp = employeeRepository.findById(reg.employeeId).orElseThrow()
        reg.requestedInTime?.let { inTime ->
            punchRepository.save(
                AttendancePunchEntity(
                    companyId = emp.companyId,
                    employeeId = emp.id,
                    businessDate = reg.businessDate,
                    punchType = PunchType.IN,
                    serverTime = inTime,
                    clientEventId = UUID.randomUUID(),
                    source = PunchSource.REGULARIZATION,
                    createdAt = now
                )
            )
        }
        reg.requestedOutTime?.let { outTime ->
            punchRepository.save(
                AttendancePunchEntity(
                    companyId = emp.companyId,
                    employeeId = emp.id,
                    businessDate = reg.businessDate,
                    punchType = PunchType.OUT,
                    serverTime = outTime,
                    clientEventId = UUID.randomUUID(),
                    source = PunchSource.REGULARIZATION,
                    createdAt = now
                )
            )
        }

        val daily = recalculateDay(emp.id, reg.businessDate, actor.userId, "REGULARIZED", forceRegularizedFlag = true)
        notificationService.enqueueInAppNotification(
            targetUserId = actor.userId,
            title = "Attendance Regularized",
            body = "Attendance for ${reg.businessDate} has been updated.",
            category = "ATTENDANCE",
            entityType = "ATTENDANCE_DAILY",
            entityId = daily.id.toString()
        )
        return daily
    }

    @Transactional
    fun recalculateDay(
        employeeId: UUID,
        businessDate: LocalDate,
        actorUserId: UUID?,
        eventType: String,
        forceRegularizedFlag: Boolean = false
    ): AttendanceDailyEntity {
        val emp = employeeRepository.findById(employeeId).orElseThrow()
        val branch = branchRepository.findById(emp.branchId).orElseThrow()
        val zone = ZoneId.of(branch.timezone)
        val shift = shiftService.resolveShiftForEmployee(employeeId, businessDate)
        val policy = resolvePolicy(emp.companyId, businessDate)
        val punches = punchRepository.findByEmployeeIdAndBusinessDateOrderByServerTimeAsc(employeeId, businessDate)
        val breaks = breakRepository.findByEmployeeIdAndBusinessDateOrderByOutTimeAsc(employeeId, businessDate)
        val movements = movementRepository.findByEmployeeIdAndBusinessDateOrderByOutTimeAsc(employeeId, businessDate)
            .associateBy { it.outTime }

        val gaps = breaks.filter { it.inTime != null }.map { b ->
            val mv = movements[b.outTime]
            GapClassification(
                outTime = b.outTime,
                inTime = b.inTime!!,
                gapType = b.breakType,
                isApprovedWork = mv?.approvalStatus == RequestApprovalStatus.APPROVED
            )
        }

        val weeklyOff = shift.weeklyOffDays.split(",").contains(businessDate.dayOfWeek.name)
        val isHoliday = isHolidayForBranch(emp.branchId, businessDate)
        val isLeaveDay = leaveRequestRepository.existsApprovedLeaveOnDate(employeeId, businessDate)

        val existing = dailyRepository.findByEmployeeIdAndBusinessDate(employeeId, businessDate)
        val prevStatus = existing?.status?.name
        val prevNet = existing?.netWorkedMinutes

        val isReg = forceRegularizedFlag ||
            (existing?.flags?.contains(AttendanceFlag.REGULARIZED.name) == true) ||
            punches.any { it.source == PunchSource.REGULARIZATION }

        val calc = calculator.calculate(
            DayCalculationInput(
                businessDate = businessDate,
                branchZone = zone,
                shift = shift,
                policy = policy,
                punches = punches,
                gaps = gaps,
                isLeaveDay = isLeaveDay,
                isHoliday = isHoliday,
                isWeeklyOff = weeklyOff,
                isRegularized = isReg,
                overtimeApproved = existing?.overtimeApproved ?: false
            )
        )

        val now = Instant.now(clock)
        val daily = existing ?: AttendanceDailyEntity(
            companyId = emp.companyId,
            employeeId = emp.id,
            businessDate = businessDate
        )
        daily.shiftId = shift.id
        daily.policyId = policy.id
        daily.status = calc.status
        daily.flags = calc.flags.map { it.name }.sorted()
        daily.firstInTime = calc.firstInTime
        daily.lastOutTime = calc.lastOutTime
        daily.countedStartTime = calc.countedStartTime
        daily.expectedExitTime = calc.expectedExitTime
        daily.grossMinutes = calc.grossMinutes
        daily.netWorkedMinutes = calc.netWorkedMinutes
        daily.paidLunchMinutes = calc.paidLunchMinutes
        daily.deductibleBreakMinutes = calc.deductibleBreakMinutes
        daily.approvedMovementMinutes = calc.approvedMovementMinutes
        daily.overtimeMinutes = calc.overtimeMinutes
        daily.calculatedAt = now

        val saved = dailyRepository.save(daily)

        attendanceAuditRepository.save(
            AttendanceAuditLogEntity(
                dailyId = saved.id,
                actorUserId = actorUserId,
                eventType = eventType,
                previousStatus = prevStatus,
                newStatus = saved.status.name,
                previousNetMinutes = prevNet,
                newNetMinutes = saved.netWorkedMinutes,
                createdAt = now
            )
        )
        return saved
    }

    @Transactional(readOnly = true)
    fun getDaySummary(employeeId: UUID, businessDate: LocalDate): DailySummaryResponse {
        val daily = dailyRepository.findByEmployeeIdAndBusinessDate(employeeId, businessDate)
            ?: throw NotFoundException("ATTENDANCE_NOT_FOUND", "No attendance record for $businessDate")
        val punches = punchRepository.findByEmployeeIdAndBusinessDateOrderByServerTimeAsc(employeeId, businessDate)
        val breaks = breakRepository.findByEmployeeIdAndBusinessDateOrderByOutTimeAsc(employeeId, businessDate)
        return DailySummaryResponse(daily, punches, breaks)
    }

    @Transactional(readOnly = true)
    fun getMyHistory(employeeId: UUID, from: LocalDate, to: LocalDate): List<AttendanceDailyEntity> =
        dailyRepository.findByEmployeeIdAndBusinessDateBetweenOrderByBusinessDateDesc(employeeId, from, to)

    @Transactional(readOnly = true)
    fun getScopedDaily(date: LocalDate): List<AttendanceDailyEntity> {
        val scope = permissionChecker.requirePermission("ATTENDANCE_READ")
        val actor = permissionChecker.currentPrincipal()
        val selfEmp = actor.employeeId?.let { employeeRepository.findById(it).orElse(null) }

        return when (scope) {
            DataScope.COMPANY -> dailyRepository.findByBusinessDateOrderByEmployeeIdAsc(date)
            DataScope.BRANCH -> {
                val branchId = selfEmp?.branchId ?: return emptyList()
                val ids = employeeRepository.findByBranchId(branchId, org.springframework.data.domain.Pageable.unpaged())
                    .content.map { it.id }
                if (ids.isEmpty()) emptyList() else dailyRepository.findByBusinessDateAndEmployeeIdInOrderByEmployeeIdAsc(date, ids)
            }
            DataScope.DEPT -> {
                val deptId = selfEmp?.departmentId ?: return emptyList()
                val ids = employeeRepository.findByDepartmentId(deptId, org.springframework.data.domain.Pageable.unpaged())
                    .content.map { it.id }
                if (ids.isEmpty()) emptyList() else dailyRepository.findByBusinessDateAndEmployeeIdInOrderByEmployeeIdAsc(date, ids)
            }
            DataScope.TEAM -> {
                val selfId = selfEmp?.id ?: return emptyList()
                val ids = employeeRepository.findByReportingManagerIdOrId(selfId, selfId, org.springframework.data.domain.Pageable.unpaged())
                    .content.map { it.id }
                if (ids.isEmpty()) emptyList() else dailyRepository.findByBusinessDateAndEmployeeIdInOrderByEmployeeIdAsc(date, ids)
            }
            DataScope.SELF -> {
                val selfId = selfEmp?.id ?: return emptyList()
                dailyRepository.findByEmployeeIdAndBusinessDate(selfId, date)?.let { listOf(it) } ?: emptyList()
            }
        }
    }

    private fun resolveBusinessDate(employeeId: UUID, serverTime: Instant, zone: ZoneId): LocalDate {
        val localDateTime = ZonedDateTime.ofInstant(serverTime, zone)
        val today = localDateTime.toLocalDate()
        val shiftToday = shiftService.resolveShiftForEmployee(employeeId, today)
        if (shiftToday.isNightShift && localDateTime.toLocalTime().isBefore(LocalTime.NOON)) {
            return today.minusDays(1)
        }
        return today
    }

    private fun resolvePolicy(companyId: UUID, date: LocalDate): AttendancePolicyEntity {
        return policyRepository.findActivePolicy(companyId, date).firstOrNull()
            ?: throw NotFoundException("POLICY_NOT_FOUND", "No active attendance policy for $date")
    }

    private fun isHolidayForBranch(branchId: UUID, date: LocalDate): Boolean {
        val branchCals = holidayCalendarRepository.findByBranchIdAndYear(branchId, date.year)
        val cals = branchCals.ifEmpty { holidayCalendarRepository.findByIsDefaultTrueAndYear(date.year) }
        if (cals.isEmpty()) return false
        return holidayRepository.findByCalendarIdInAndHolidayDate(cals.map { it.id }, date)
            .any { !it.isOptional }
    }
}

