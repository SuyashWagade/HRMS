package com.company.hrms.reporting

import com.company.hrms.identity.PermissionChecker
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.*
import java.time.LocalDate

@RestController
@RequestMapping("/api/v1/reports")
class ReportingController(
    private val reportingService: ReportingService,
    private val permissionChecker: PermissionChecker
) {
    @GetMapping("/dashboard")
    fun dashboard(@RequestParam(required = false) date: LocalDate?): HrDashboardDto {
        permissionChecker.requirePermission("ATTENDANCE_READ")
        return reportingService.getDashboard(date)
    }

    @GetMapping("/attendance/export")
    fun exportAttendance(@RequestParam date: LocalDate): ResponseEntity<ByteArray> {
        permissionChecker.requirePermission("ATTENDANCE_READ")
        val csv = reportingService.exportAttendanceCsv(date)
        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"attendance-$date.csv\"")
            .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
            .body(csv.toByteArray(Charsets.UTF_8))
    }
}

