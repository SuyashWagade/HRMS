package com.company.hrms.attendance

import com.company.hrms.shift.ShiftEntity
import org.springframework.stereotype.Component
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

data class GapClassification(
    val outTime: Instant,
    val inTime: Instant,
    val gapType: GapType,
    val isApprovedWork: Boolean
)

data class DayCalculationInput(
    val businessDate: LocalDate,
    val branchZone: ZoneId,
    val shift: ShiftEntity,
    val policy: AttendancePolicyEntity,
    val punches: List<AttendancePunchEntity>,
    val gaps: List<GapClassification>,
    val isLeaveDay: Boolean = false,
    val isHoliday: Boolean = false,
    val isWeeklyOff: Boolean = false,
    val isRegularized: Boolean = false,
    val overtimeApproved: Boolean = false
)

data class DayCalculationResult(
    val status: AttendanceStatus,
    val flags: Set<AttendanceFlag>,
    val firstInTime: Instant?,
    val lastOutTime: Instant?,
    val countedStartTime: Instant?,
    val expectedExitTime: Instant?,
    val grossMinutes: Int,
    val netWorkedMinutes: Int,
    val paidLunchMinutes: Int,
    val deductibleBreakMinutes: Int,
    val approvedMovementMinutes: Int,
    val overtimeMinutes: Int
)

@Component
class AttendanceCalculator {

    fun calculate(input: DayCalculationInput): DayCalculationResult {
        val sortedPunches = input.punches.sortedBy { it.serverTime }
        val flags = mutableSetOf<AttendanceFlag>()

        if (sortedPunches.any { it.isOffline }) {
            flags.add(AttendanceFlag.OFFLINE_REVIEW)
        }
        if (input.isRegularized) {
            flags.add(AttendanceFlag.REGULARIZED)
        }

        if (sortedPunches.isEmpty()) {
            val status = when {
                input.isLeaveDay -> AttendanceStatus.LEAVE
                input.isHoliday -> AttendanceStatus.HOLIDAY
                input.isWeeklyOff -> AttendanceStatus.WEEKLY_OFF
                else -> AttendanceStatus.ABSENT
            }
            return DayCalculationResult(
                status = status,
                flags = flags,
                firstInTime = null,
                lastOutTime = null,
                countedStartTime = null,
                expectedExitTime = null,
                grossMinutes = 0,
                netWorkedMinutes = 0,
                paidLunchMinutes = 0,
                deductibleBreakMinutes = 0,
                approvedMovementMinutes = 0,
                overtimeMinutes = 0
            )
        }

        val firstIn = sortedPunches.firstOrNull { it.punchType == PunchType.IN }?.serverTime
        val windowStart = ZonedDateTime.of(input.businessDate, input.shift.checkInWindowStart, input.branchZone).toInstant()
        val windowEnd = ZonedDateTime.of(input.businessDate, input.shift.checkInWindowEnd, input.branchZone).toInstant()

        val countedStart = if (firstIn != null && firstIn.isBefore(windowStart)) windowStart else firstIn
        if (firstIn != null && firstIn.isAfter(windowEnd)) {
            flags.add(AttendanceFlag.LATE)
        }

        // Check for missing OUT punch (an open IN without a matching OUT)
        var openIn: Instant? = null
        val intervals = mutableListOf<Pair<Instant, Instant>>()
        for (p in sortedPunches) {
            if (p.punchType == PunchType.IN) {
                if (openIn == null) openIn = p.serverTime
            } else {
                if (openIn != null) {
                    intervals.add(openIn to p.serverTime)
                    openIn = null
                }
            }
        }

        val gapStats = evaluateGaps(input.gaps, input.shift.paidLunchMinutes)
        val expectedExit = countedStart?.plusSeconds((input.shift.requiredNetMinutes + gapStats.deductibleMinutes) * 60L)

        if (openIn != null || intervals.isEmpty()) {
            flags.add(AttendanceFlag.MISSING_PUNCH)
            return DayCalculationResult(
                status = AttendanceStatus.PENDING,
                flags = flags,
                firstInTime = firstIn,
                lastOutTime = sortedPunches.lastOrNull { it.punchType == PunchType.OUT }?.serverTime,
                countedStartTime = countedStart,
                expectedExitTime = expectedExit,
                grossMinutes = 0,
                netWorkedMinutes = 0,
                paidLunchMinutes = gapStats.paidLunchMinutes,
                deductibleBreakMinutes = gapStats.deductibleMinutes,
                approvedMovementMinutes = gapStats.approvedWorkMinutes,
                overtimeMinutes = 0
            )
        }

        val lastOut = intervals.last().second
        val grossMinutes = if (firstIn != null) {
            Duration.between(firstIn, lastOut).toMinutes().toInt().coerceAtLeast(0)
        } else 0

        val actualInOutMinutes = intervals.sumOf { (s, e) ->
            Duration.between(s, e).toMinutes().toInt().coerceAtLeast(0)
        }

        // Adjust for early check-in before windowStart (clamped to countedStart)
        val preWindowMinutes = if (firstIn != null && countedStart != null && firstIn.isBefore(countedStart)) {
            Duration.between(firstIn, countedStart).toMinutes().toInt()
        } else 0

        val rawWorkedMinutes = when (input.policy.calculationMode) {
            CalculationMode.ACTUAL_INTERVALS -> {
                (actualInOutMinutes - preWindowMinutes + gapStats.paidLunchMinutes + gapStats.approvedWorkMinutes)
                    .coerceAtLeast(0)
            }
            CalculationMode.FIRST_IN_LAST_OUT -> {
                val spanFromCounted = if (countedStart != null) {
                    Duration.between(countedStart, lastOut).toMinutes().toInt().coerceAtLeast(0)
                } else 0
                (spanFromCounted - gapStats.deductibleMinutes).coerceAtLeast(0)
            }
        }

        if (expectedExit != null && lastOut.isBefore(expectedExit)) {
            flags.add(AttendanceFlag.EARLY_DEPARTURE)
        }

        val status = when {
            rawWorkedMinutes >= input.shift.requiredNetMinutes -> AttendanceStatus.PRESENT
            rawWorkedMinutes >= 420 -> { // 7h to under 9h
                flags.add(AttendanceFlag.INCOMPLETE_HOURS)
                AttendanceStatus.PRESENT
            }
            rawWorkedMinutes >= 270 -> AttendanceStatus.HALF_DAY // 4.5h to under 7h
            else -> AttendanceStatus.ABSENT
        }

        val extraMinutes = (rawWorkedMinutes - input.shift.requiredNetMinutes).coerceAtLeast(0)
        val eligibleOvertime = if (extraMinutes > input.policy.overtimeThresholdMinutes) extraMinutes else 0
        if (eligibleOvertime > 0 && input.overtimeApproved) {
            flags.add(AttendanceFlag.OVERTIME)
        }

        return DayCalculationResult(
            status = status,
            flags = flags,
            firstInTime = firstIn,
            lastOutTime = lastOut,
            countedStartTime = countedStart,
            expectedExitTime = expectedExit,
            grossMinutes = grossMinutes,
            netWorkedMinutes = rawWorkedMinutes,
            paidLunchMinutes = gapStats.paidLunchMinutes,
            deductibleBreakMinutes = gapStats.deductibleMinutes,
            approvedMovementMinutes = gapStats.approvedWorkMinutes,
            overtimeMinutes = eligibleOvertime
        )
    }

    private data class GapStats(
        val paidLunchMinutes: Int,
        val deductibleMinutes: Int,
        val approvedWorkMinutes: Int
    )

    private fun evaluateGaps(gaps: List<GapClassification>, maxPaidLunchMinutes: Int): GapStats {
        var totalLunch = 0
        var approvedWork = 0
        var deductibleOther = 0

        for (gap in gaps) {
            val mins = Duration.between(gap.outTime, gap.inTime).toMinutes().toInt().coerceAtLeast(0)
            when (gap.gapType) {
                GapType.LUNCH -> totalLunch += mins
                GapType.OFFICIAL_WORK, GapType.CLIENT_VISIT, GapType.BANK_WORK, GapType.MEDICAL -> {
                    if (gap.isApprovedWork) approvedWork += mins else deductibleOther += mins
                }
                GapType.PERSONAL, GapType.OTHER -> deductibleOther += mins
            }
        }

        val paidLunch = totalLunch.coerceAtMost(maxPaidLunchMinutes)
        val excessLunch = (totalLunch - maxPaidLunchMinutes).coerceAtLeast(0)
        return GapStats(
            paidLunchMinutes = paidLunch,
            deductibleMinutes = excessLunch + deductibleOther,
            approvedWorkMinutes = approvedWork
        )
    }
}

