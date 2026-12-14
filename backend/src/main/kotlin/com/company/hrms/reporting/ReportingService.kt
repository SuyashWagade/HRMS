package com.company.hrms.reporting

import com.company.hrms.approval.ApprovalInstanceRepository
import com.company.hrms.attendance.AttendanceFlag
import com.company.hrms.attendance.AttendanceService
import com.company.hrms.attendance.AttendanceStatus
import com.company.hrms.employee.EmployeeRepository
import com.company.hrms.employee.EmployeeStatus
import com.company.hrms.identity.PermissionChecker
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId

data class HrDashboardDto(
    val date: LocalDate,
    val totalHeadcount: Long,
    val activeHeadcount: Long,
    val attritionCount: Long,
    val presentCount: Int,
    val halfDayCount: Int,
    val absentCount: Int,
    val leaveCount: Int,
    val lateCount: Int,
    val pendingApprovalsForMe: Long
)

@Service
class ReportingService(
    private val employeeRepository: EmployeeRepository,
    private val attendanceService: AttendanceService,
    private val approvalInstanceRepository: ApprovalInstanceRepository,
    private val permissionChecker: PermissionChecker,
    private val clock: Clock
) {
    private val ist = ZoneId.of("Asia/Kolkata")

    @Transactional(readOnly = true)
    fun getDashboard(date: LocalDate? = null): HrDashboardDto {
        val targetDate = date ?: LocalDate.now(clock.withZone(ist))
        val actor = permissionChecker.currentPrincipal()
        val scopedDaily = attendanceService.getScopedDaily(targetDate)

        val allEmployees = employeeRepository.findAll()
        val activeCount = allEmployees.count {
            it.status in setOf(EmployeeStatus.ACTIVE, EmployeeStatus.PROBATION, EmployeeStatus.CONFIRMED, EmployeeStatus.NOTICE_PERIOD)
        }.toLong()
        val attritionCount = allEmployees.count {
            it.status in setOf(EmployeeStatus.RESIGNED, EmployeeStatus.TERMINATED)
        }.toLong()

        val pendingApprovals = approvalInstanceRepository
            .findPendingForApprover(actor.userId, PageRequest.of(0, 1))
            .totalElements

        return HrDashboardDto(
            date = targetDate,
            totalHeadcount = allEmployees.size.toLong(),
            activeHeadcount = activeCount,
            attritionCount = attritionCount,
            presentCount = scopedDaily.count { it.status == AttendanceStatus.PRESENT },
            halfDayCount = scopedDaily.count { it.status == AttendanceStatus.HALF_DAY },
            absentCount = scopedDaily.count { it.status == AttendanceStatus.ABSENT },
            leaveCount = scopedDaily.count { it.status == AttendanceStatus.LEAVE },
            lateCount = scopedDaily.count { it.flags.contains(AttendanceFlag.LATE.name) },
            pendingApprovalsForMe = pendingApprovals
        )
    }

    @Transactional(readOnly = true)
    fun exportAttendanceCsv(date: LocalDate): String {
        val rows = attendanceService.getScopedDaily(date)
        val empMap = employeeRepository.findAllById(rows.map { it.employeeId }.distinct())
            .associateBy { it.id }

        val sb = StringBuilder()
        sb.appendLine("EmployeeCode,EmployeeName,Date,Status,Flags,NetMinutes,DeductibleBreakMinutes,OvertimeMinutes")
        for (r in rows) {
            val emp = empMap[r.employeeId]
            val code = csvSafe(emp?.employeeCode ?: r.employeeId.toString())
            val name = csvSafe(if (emp != null) "${emp.firstName} ${emp.lastName}" else "Unknown")
            val flags = csvSafe(r.flags.joinToString(";"))
            sb.appendLine("$code,$name,${r.businessDate},${r.status},$flags,${r.netWorkedMinutes},${r.deductibleBreakMinutes},${r.overtimeMinutes}")
        }
        return sb.toString()
    }

    /**
     * Prevents CSV/Excel formula injection (DDE/macro execution) by neutralizing leading =, +, -, @, \t, \r.
     */
    fun csvSafe(value: String): String {
        val trimmed = value.replace("\"", "\"\"")
        val neutralized = if (trimmed.isNotEmpty() && trimmed[0] in charArrayOf('=', '+', '-', '@', '\t', '\r')) {
            "'$trimmed"
        } else {
            trimmed
        }
        return "\"$neutralized\""
    }
}

