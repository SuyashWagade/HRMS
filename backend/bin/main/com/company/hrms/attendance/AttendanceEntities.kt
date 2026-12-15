package com.company.hrms.attendance

import jakarta.persistence.*
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

enum class CalculationMode {
    ACTUAL_INTERVALS, FIRST_IN_LAST_OUT
}

enum class PunchType {
    IN, OUT
}

enum class PunchSource {
    MOBILE, WEB, BIOMETRIC_DEVICE, REGULARIZATION
}

enum class AttendanceStatus {
    PRESENT, HALF_DAY, ABSENT, LEAVE, HOLIDAY, WEEKLY_OFF, PENDING
}

enum class AttendanceFlag {
    LATE, EARLY_DEPARTURE, INCOMPLETE_HOURS, OVERTIME, MISSING_PUNCH, OFFLINE_REVIEW, REGULARIZED
}

enum class GapType {
    LUNCH, PERSONAL, OFFICIAL_WORK, CLIENT_VISIT, BANK_WORK, MEDICAL, OTHER
}

enum class MovementType {
    OFFICIAL_WORK, CLIENT_VISIT, BANK_WORK, MEDICAL, PERSONAL, OTHER
}

enum class RequestApprovalStatus {
    PENDING, APPROVED, REJECTED, CANCELLED
}

@Entity
@Table(name = "attendance_policies")
class AttendancePolicyEntity(
    @Id
    val id: UUID = UUID.randomUUID(),

    @Column(name = "company_id", nullable = false)
    val companyId: UUID,

    @Column(nullable = false)
    var name: String,

    @Enumerated(EnumType.STRING)
    @Column(name = "calculation_mode", nullable = false)
    var calculationMode: CalculationMode = CalculationMode.ACTUAL_INTERVALS,

    @Column(name = "overtime_threshold_minutes", nullable = false)
    var overtimeThresholdMinutes: Int = 30,

    @Column(name = "allow_location_capture", nullable = false)
    var allowLocationCapture: Boolean = false,

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "movement_limits_json", columnDefinition = "jsonb", nullable = false)
    var movementLimitsJson: Map<String, Int> = emptyMap(),

    @Column(name = "effective_from", nullable = false)
    var effectiveFrom: LocalDate = LocalDate.now(),

    @Column(name = "effective_to")
    var effectiveTo: LocalDate? = null,

    @Column(name = "is_active", nullable = false)
    var isActive: Boolean = true,

    @Column(name = "created_at", nullable = false)
    val createdAt: Instant = Instant.now()
)

@Entity
@Table(name = "attendance_punches")
class AttendancePunchEntity(
    @Id
    val id: UUID = UUID.randomUUID(),

    @Column(name = "company_id", nullable = false)
    val companyId: UUID,

    @Column(name = "employee_id", nullable = false)
    val employeeId: UUID,

    @Column(name = "business_date", nullable = false)
    val businessDate: LocalDate,

    @Enumerated(EnumType.STRING)
    @Column(name = "punch_type", nullable = false)
    val punchType: PunchType,

    @Column(name = "server_time", nullable = false)
    val serverTime: Instant,

    @Column(name = "device_time")
    val deviceTime: Instant? = null,

    @Column(name = "is_offline", nullable = false)
    val isOffline: Boolean = false,

    @Column(name = "client_event_id", nullable = false, unique = true)
    val clientEventId: UUID,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    val source: PunchSource = PunchSource.MOBILE,

    val latitude: BigDecimal? = null,
    val longitude: BigDecimal? = null,

    @Column(name = "created_at", nullable = false)
    val createdAt: Instant = Instant.now()
)

@Entity
@Table(name = "attendance_daily")
class AttendanceDailyEntity(
    @Id
    val id: UUID = UUID.randomUUID(),

    @Column(name = "company_id", nullable = false)
    val companyId: UUID,

    @Column(name = "employee_id", nullable = false)
    val employeeId: UUID,

    @Column(name = "business_date", nullable = false)
    val businessDate: LocalDate,

    @Column(name = "shift_id")
    var shiftId: UUID? = null,

    @Column(name = "policy_id")
    var policyId: UUID? = null,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    var status: AttendanceStatus = AttendanceStatus.ABSENT,

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", nullable = false)
    var flags: List<String> = emptyList(),

    @Column(name = "first_in_time")
    var firstInTime: Instant? = null,

    @Column(name = "last_out_time")
    var lastOutTime: Instant? = null,

    @Column(name = "counted_start_time")
    var countedStartTime: Instant? = null,

    @Column(name = "expected_exit_time")
    var expectedExitTime: Instant? = null,

    @Column(name = "gross_minutes", nullable = false)
    var grossMinutes: Int = 0,

    @Column(name = "net_worked_minutes", nullable = false)
    var netWorkedMinutes: Int = 0,

    @Column(name = "paid_lunch_minutes", nullable = false)
    var paidLunchMinutes: Int = 0,

    @Column(name = "deductible_break_minutes", nullable = false)
    var deductibleBreakMinutes: Int = 0,

    @Column(name = "approved_movement_minutes", nullable = false)
    var approvedMovementMinutes: Int = 0,

    @Column(name = "overtime_minutes", nullable = false)
    var overtimeMinutes: Int = 0,

    @Column(name = "overtime_approved", nullable = false)
    var overtimeApproved: Boolean = false,

    @Column(name = "is_locked", nullable = false)
    var isLocked: Boolean = false,

    @Column(name = "calculated_at", nullable = false)
    var calculatedAt: Instant = Instant.now()
)

@Entity
@Table(name = "attendance_breaks")
class AttendanceBreakEntity(
    @Id
    val id: UUID = UUID.randomUUID(),

    @Column(name = "daily_id", nullable = false)
    val dailyId: UUID,

    @Column(name = "employee_id", nullable = false)
    val employeeId: UUID,

    @Column(name = "business_date", nullable = false)
    val businessDate: LocalDate,

    @Column(name = "out_time", nullable = false)
    val outTime: Instant,

    @Column(name = "in_time")
    var inTime: Instant? = null,

    @Column(name = "duration_minutes", nullable = false)
    var durationMinutes: Int = 0,

    @Enumerated(EnumType.STRING)
    @Column(name = "break_type", nullable = false)
    var breakType: GapType,

    @Column(name = "is_deductible", nullable = false)
    var isDeductible: Boolean = true,

    @Column(name = "created_at", nullable = false)
    val createdAt: Instant = Instant.now()
)

@Entity
@Table(name = "outside_movements")
class OutsideMovementEntity(
    @Id
    val id: UUID = UUID.randomUUID(),

    @Column(name = "company_id", nullable = false)
    val companyId: UUID,

    @Column(name = "employee_id", nullable = false)
    val employeeId: UUID,

    @Column(name = "daily_id")
    var dailyId: UUID? = null,

    @Column(name = "business_date", nullable = false)
    val businessDate: LocalDate,

    @Enumerated(EnumType.STRING)
    @Column(name = "movement_type", nullable = false)
    val movementType: MovementType,

    @Column(name = "out_time", nullable = false)
    val outTime: Instant,

    @Column(name = "in_time")
    var inTime: Instant? = null,

    @Column(name = "duration_minutes", nullable = false)
    var durationMinutes: Int = 0,

    @Column(nullable = false)
    val reason: String,

    @Enumerated(EnumType.STRING)
    @Column(name = "approval_status", nullable = false)
    var approvalStatus: RequestApprovalStatus = RequestApprovalStatus.PENDING,

    @Column(name = "created_at", nullable = false)
    val createdAt: Instant = Instant.now(),

    @Column(name = "updated_at", nullable = false)
    var updatedAt: Instant = Instant.now()
)

@Entity
@Table(name = "attendance_regularization")
class AttendanceRegularizationEntity(
    @Id
    val id: UUID = UUID.randomUUID(),

    @Column(name = "company_id", nullable = false)
    val companyId: UUID,

    @Column(name = "employee_id", nullable = false)
    val employeeId: UUID,

    @Column(name = "daily_id")
    var dailyId: UUID? = null,

    @Column(name = "business_date", nullable = false)
    val businessDate: LocalDate,

    @Column(name = "requested_in_time")
    val requestedInTime: Instant? = null,

    @Column(name = "requested_out_time")
    val requestedOutTime: Instant? = null,

    @Column(nullable = false)
    val reason: String,

    @Enumerated(EnumType.STRING)
    @Column(name = "approval_status", nullable = false)
    var approvalStatus: RequestApprovalStatus = RequestApprovalStatus.PENDING,

    @Column(name = "created_at", nullable = false)
    val createdAt: Instant = Instant.now(),

    @Column(name = "updated_at", nullable = false)
    var updatedAt: Instant = Instant.now()
)

@Entity
@Table(name = "attendance_audit_logs")
class AttendanceAuditLogEntity(
    @Id
    val id: UUID = UUID.randomUUID(),

    @Column(name = "daily_id", nullable = false)
    val dailyId: UUID,

    @Column(name = "actor_user_id")
    val actorUserId: UUID? = null,

    @Column(name = "event_type", nullable = false)
    val eventType: String,

    @Column(name = "previous_status")
    val previousStatus: String? = null,

    @Column(name = "new_status")
    val newStatus: String? = null,

    @Column(name = "previous_net_minutes")
    val previousNetMinutes: Int? = null,

    @Column(name = "new_net_minutes")
    val newNetMinutes: Int? = null,

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", nullable = false)
    val details: Map<String, Any?> = emptyMap(),

    @Column(name = "created_at", nullable = false)
    val createdAt: Instant = Instant.now()
)

