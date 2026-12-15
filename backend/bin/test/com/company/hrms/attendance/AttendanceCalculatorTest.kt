package com.company.hrms.attendance

import com.company.hrms.shift.ShiftEntity
import com.company.hrms.shift.ShiftType
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID

class AttendanceCalculatorTest {

    private val calculator = AttendanceCalculator()
    private val ist = ZoneId.of("Asia/Kolkata")
    private val date = LocalDate.of(2026, 4, 6) // Monday
    private val companyId = UUID.randomUUID()
    private val empId = UUID.randomUUID()

    private val flexShift = ShiftEntity(
        companyId = companyId,
        code = "FLEX-9H",
        name = "Flexible 9h",
        shiftType = ShiftType.FLEXIBLE,
        startTime = LocalTime.of(9, 0),
        endTime = LocalTime.of(18, 0),
        checkInWindowStart = LocalTime.of(9, 0),
        checkInWindowEnd = LocalTime.of(10, 30),
        requiredNetMinutes = 540,
        paidLunchMinutes = 60
    )

    private val defaultPolicy = AttendancePolicyEntity(
        companyId = companyId,
        name = "Actual Intervals",
        calculationMode = CalculationMode.ACTUAL_INTERVALS,
        overtimeThresholdMinutes = 30
    )

    private fun at(hour: Int, min: Int, d: LocalDate = date): Instant =
        ZonedDateTime.of(d, LocalTime.of(hour, min), ist).toInstant()

    private fun punch(type: PunchType, time: Instant, offline: Boolean = false) = AttendancePunchEntity(
        companyId = companyId,
        employeeId = empId,
        businessDate = date,
        punchType = type,
        serverTime = time,
        isOffline = offline,
        clientEventId = UUID.randomUUID()
    )

    @Test
    fun `check-in at 09_00 and out at 18_00 is PRESENT with expected exit 18_00`() {
        val res = calculator.calculate(
            DayCalculationInput(
                businessDate = date,
                branchZone = ist,
                shift = flexShift,
                policy = defaultPolicy,
                punches = listOf(punch(PunchType.IN, at(9, 0)), punch(PunchType.OUT, at(18, 0))),
                gaps = emptyList()
            )
        )
        assertEquals(AttendanceStatus.PRESENT, res.status)
        assertEquals(at(18, 0), res.expectedExitTime)
        assertTrue(res.flags.isEmpty())
    }

    @Test
    fun `check-in at 09_15 with 30m personal outing expects exit at 18_45`() {
        val outBreak = at(15, 0)
        val inBreak = at(15, 30)
        val res = calculator.calculate(
            DayCalculationInput(
                businessDate = date,
                branchZone = ist,
                shift = flexShift,
                policy = defaultPolicy,
                punches = listOf(
                    punch(PunchType.IN, at(9, 15)),
                    punch(PunchType.OUT, outBreak),
                    punch(PunchType.IN, inBreak),
                    punch(PunchType.OUT, at(18, 45))
                ),
                gaps = listOf(GapClassification(outBreak, inBreak, GapType.PERSONAL, isApprovedWork = false))
            )
        )
        assertEquals(AttendanceStatus.PRESENT, res.status)
        assertEquals(30, res.deductibleBreakMinutes)
        assertEquals(540, res.netWorkedMinutes)
        assertEquals(at(18, 45), res.expectedExitTime)
    }

    @Test
    fun `check-in at 10_30 and out at 19_30 is PRESENT without LATE flag`() {
        val res = calculator.calculate(
            DayCalculationInput(
                businessDate = date,
                branchZone = ist,
                shift = flexShift,
                policy = defaultPolicy,
                punches = listOf(punch(PunchType.IN, at(10, 30)), punch(PunchType.OUT, at(19, 30))),
                gaps = emptyList()
            )
        )
        assertEquals(AttendanceStatus.PRESENT, res.status)
        assertFalse(res.flags.contains(AttendanceFlag.LATE))
        assertEquals(at(19, 30), res.expectedExitTime)
    }

    @Test
    fun `check-in before 09_00 clamps countedStart to 09_00`() {
        val res = calculator.calculate(
            DayCalculationInput(
                businessDate = date,
                branchZone = ist,
                shift = flexShift,
                policy = defaultPolicy,
                punches = listOf(punch(PunchType.IN, at(8, 30)), punch(PunchType.OUT, at(18, 0))),
                gaps = emptyList()
            )
        )
        assertEquals(at(8, 30), res.firstInTime)
        assertEquals(at(9, 0), res.countedStartTime)
        assertEquals(at(18, 0), res.expectedExitTime)
        assertEquals(AttendanceStatus.PRESENT, res.status)
    }

    @Test
    fun `check-in after 10_30 is flagged LATE`() {
        val res = calculator.calculate(
            DayCalculationInput(
                businessDate = date,
                branchZone = ist,
                shift = flexShift,
                policy = defaultPolicy,
                punches = listOf(punch(PunchType.IN, at(10, 45)), punch(PunchType.OUT, at(19, 45))),
                gaps = emptyList()
            )
        )
        assertEquals(AttendanceStatus.PRESENT, res.status)
        assertTrue(res.flags.contains(AttendanceFlag.LATE))
    }

    @Test
    fun `many exits and returns with 45m paid lunch and 30m approved client visit`() {
        val lunchOut = at(13, 0)
        val lunchIn = at(13, 45)
        val visitOut = at(16, 0)
        val visitIn = at(16, 30)
        val res = calculator.calculate(
            DayCalculationInput(
                businessDate = date,
                branchZone = ist,
                shift = flexShift,
                policy = defaultPolicy,
                punches = listOf(
                    punch(PunchType.IN, at(9, 0)),
                    punch(PunchType.OUT, lunchOut),
                    punch(PunchType.IN, lunchIn),
                    punch(PunchType.OUT, visitOut),
                    punch(PunchType.IN, visitIn),
                    punch(PunchType.OUT, at(18, 0))
                ),
                gaps = listOf(
                    GapClassification(lunchOut, lunchIn, GapType.LUNCH, isApprovedWork = false),
                    GapClassification(visitOut, visitIn, GapType.CLIENT_VISIT, isApprovedWork = true)
                )
            )
        )
        assertEquals(AttendanceStatus.PRESENT, res.status)
        assertEquals(45, res.paidLunchMinutes)
        assertEquals(30, res.approvedMovementMinutes)
        assertEquals(0, res.deductibleBreakMinutes)
        assertEquals(540, res.netWorkedMinutes)
    }

    @Test
    fun `missing OUT punch produces PENDING and MISSING_PUNCH without inventing OUT`() {
        val res = calculator.calculate(
            DayCalculationInput(
                businessDate = date,
                branchZone = ist,
                shift = flexShift,
                policy = defaultPolicy,
                punches = listOf(punch(PunchType.IN, at(9, 15))),
                gaps = emptyList()
            )
        )
        assertEquals(AttendanceStatus.PENDING, res.status)
        assertTrue(res.flags.contains(AttendanceFlag.MISSING_PUNCH))
        assertNull(res.lastOutTime)
    }

    @Test
    fun `short hours thresholds produce INCOMPLETE_HOURS, HALF_DAY, and ABSENT`() {
        val eightHours = calculator.calculate(
            DayCalculationInput(
                businessDate = date, branchZone = ist, shift = flexShift, policy = defaultPolicy,
                punches = listOf(punch(PunchType.IN, at(9, 0)), punch(PunchType.OUT, at(17, 0))),
                gaps = emptyList()
            )
        )
        assertEquals(AttendanceStatus.PRESENT, eightHours.status)
        assertTrue(eightHours.flags.contains(AttendanceFlag.INCOMPLETE_HOURS))
        assertTrue(eightHours.flags.contains(AttendanceFlag.EARLY_DEPARTURE))

        val fiveHours = calculator.calculate(
            DayCalculationInput(
                businessDate = date, branchZone = ist, shift = flexShift, policy = defaultPolicy,
                punches = listOf(punch(PunchType.IN, at(9, 0)), punch(PunchType.OUT, at(14, 0))),
                gaps = emptyList()
            )
        )
        assertEquals(AttendanceStatus.HALF_DAY, fiveHours.status)

        val threeHours = calculator.calculate(
            DayCalculationInput(
                businessDate = date, branchZone = ist, shift = flexShift, policy = defaultPolicy,
                punches = listOf(punch(PunchType.IN, at(9, 0)), punch(PunchType.OUT, at(12, 0))),
                gaps = emptyList()
            )
        )
        assertEquals(AttendanceStatus.ABSENT, threeHours.status)
    }

    @Test
    fun `overtime counts beyond 30 extra minutes when approved`() {
        val res = calculator.calculate(
            DayCalculationInput(
                businessDate = date, branchZone = ist, shift = flexShift, policy = defaultPolicy,
                punches = listOf(punch(PunchType.IN, at(9, 0)), punch(PunchType.OUT, at(19, 0))),
                gaps = emptyList(),
                overtimeApproved = true
            )
        )
        assertEquals(AttendanceStatus.PRESENT, res.status)
        assertEquals(60, res.overtimeMinutes)
        assertTrue(res.flags.contains(AttendanceFlag.OVERTIME))
    }

    @Test
    fun `night shift across midnight calculates net minutes accurately`() {
        val nightShift = ShiftEntity(
            companyId = companyId, code = "NIGHT", name = "Night", shiftType = ShiftType.NIGHT,
            startTime = LocalTime.of(22, 0), endTime = LocalTime.of(7, 0),
            checkInWindowStart = LocalTime.of(22, 0), checkInWindowEnd = LocalTime.of(22, 30),
            requiredNetMinutes = 540, paidLunchMinutes = 60, isNightShift = true
        )
        val res = calculator.calculate(
            DayCalculationInput(
                businessDate = date, branchZone = ist, shift = nightShift, policy = defaultPolicy,
                punches = listOf(
                    punch(PunchType.IN, at(22, 0, date)),
                    punch(PunchType.OUT, at(7, 0, date.plusDays(1)))
                ),
                gaps = emptyList()
            )
        )
        assertEquals(AttendanceStatus.PRESENT, res.status)
        assertEquals(540, res.netWorkedMinutes)
    }

    @Test
    fun `leave day and holiday with no punches return LEAVE and HOLIDAY`() {
        val leaveRes = calculator.calculate(
            DayCalculationInput(
                businessDate = date, branchZone = ist, shift = flexShift, policy = defaultPolicy,
                punches = emptyList(), gaps = emptyList(), isLeaveDay = true
            )
        )
        assertEquals(AttendanceStatus.LEAVE, leaveRes.status)

        val holidayRes = calculator.calculate(
            DayCalculationInput(
                businessDate = date, branchZone = ist, shift = flexShift, policy = defaultPolicy,
                punches = emptyList(), gaps = emptyList(), isHoliday = true
            )
        )
        assertEquals(AttendanceStatus.HOLIDAY, holidayRes.status)
    }
}

