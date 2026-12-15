package com.company.hrms.shift

import jakarta.persistence.*
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

enum class ShiftType {
    FIXED, FLEXIBLE, ROTATIONAL, NIGHT
}

enum class AssignmentTargetType {
    EMPLOYEE, DEPARTMENT
}

enum class HolidayType {
    NATIONAL, STATE, BRANCH, OPTIONAL
}

@Entity
@Table(name = "shifts")
class ShiftEntity(
    @Id
    val id: UUID = UUID.randomUUID(),

    @Column(name = "company_id", nullable = false)
    val companyId: UUID,

    @Column(nullable = false)
    val code: String,

    @Column(nullable = false)
    var name: String,

    @Enumerated(EnumType.STRING)
    @Column(name = "shift_type", nullable = false)
    var shiftType: ShiftType,

    @Column(name = "start_time", nullable = false)
    var startTime: LocalTime,

    @Column(name = "end_time", nullable = false)
    var endTime: LocalTime,

    @Column(name = "check_in_window_start", nullable = false)
    var checkInWindowStart: LocalTime,

    @Column(name = "check_in_window_end", nullable = false)
    var checkInWindowEnd: LocalTime,

    @Column(name = "required_net_minutes", nullable = false)
    var requiredNetMinutes: Int = 540,

    @Column(name = "paid_lunch_minutes", nullable = false)
    var paidLunchMinutes: Int = 60,

    @Column(name = "punch_window_start_offset_min", nullable = false)
    var punchWindowStartOffsetMin: Int = -120,

    @Column(name = "punch_window_end_offset_min", nullable = false)
    var punchWindowEndOffsetMin: Int = 240,

    @Column(name = "weekly_off_days", nullable = false)
    var weeklyOffDays: String = "SATURDAY,SUNDAY",

    @Column(name = "is_night_shift", nullable = false)
    var isNightShift: Boolean = false,

    @Column(name = "is_active", nullable = false)
    var isActive: Boolean = true,

    @Column(name = "created_at", nullable = false)
    val createdAt: Instant = Instant.now(),

    @Column(name = "updated_at", nullable = false)
    var updatedAt: Instant = Instant.now()
)

@Entity
@Table(name = "shift_assignments")
class ShiftAssignmentEntity(
    @Id
    val id: UUID = UUID.randomUUID(),

    @Column(name = "company_id", nullable = false)
    val companyId: UUID,

    @Column(name = "shift_id", nullable = false)
    val shiftId: UUID,

    @Enumerated(EnumType.STRING)
    @Column(name = "target_type", nullable = false)
    val targetType: AssignmentTargetType,

    @Column(name = "employee_id")
    val employeeId: UUID? = null,

    @Column(name = "department_id")
    val departmentId: UUID? = null,

    @Column(name = "effective_from", nullable = false)
    val effectiveFrom: LocalDate,

    @Column(name = "effective_to")
    var effectiveTo: LocalDate? = null,

    @Column(name = "assigned_by_user_id")
    val assignedByUserId: UUID? = null,

    @Column(name = "created_at", nullable = false)
    val createdAt: Instant = Instant.now()
)

@Entity
@Table(name = "holiday_calendars")
class HolidayCalendarEntity(
    @Id
    val id: UUID = UUID.randomUUID(),

    @Column(name = "company_id", nullable = false)
    val companyId: UUID,

    @Column(name = "branch_id")
    val branchId: UUID? = null,

    @Column(nullable = false)
    val name: String,

    @Column(nullable = false)
    val year: Int,

    @Column(name = "state_name")
    val stateName: String? = null,

    @Column(name = "is_default", nullable = false)
    val isDefault: Boolean = false,

    @Column(name = "created_at", nullable = false)
    val createdAt: Instant = Instant.now()
)

@Entity
@Table(name = "holidays")
class HolidayEntity(
    @Id
    val id: UUID = UUID.randomUUID(),

    @Column(name = "calendar_id", nullable = false)
    val calendarId: UUID,

    @Column(name = "holiday_date", nullable = false)
    val holidayDate: LocalDate,

    @Column(nullable = false)
    val name: String,

    @Enumerated(EnumType.STRING)
    @Column(name = "holiday_type", nullable = false)
    val holidayType: HolidayType,

    @Column(name = "is_optional", nullable = false)
    val isOptional: Boolean = false
)

