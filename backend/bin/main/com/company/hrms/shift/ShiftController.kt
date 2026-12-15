package com.company.hrms.shift

import com.company.hrms.identity.PermissionChecker
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.*
import java.time.LocalDate
import java.util.UUID

@RestController
@RequestMapping("/api/v1/shifts")
class ShiftController(
    private val shiftService: ShiftService,
    private val permissionChecker: PermissionChecker
) {
    @GetMapping
    fun listShifts(): List<ShiftEntity> {
        permissionChecker.requirePermission("SHIFT_READ")
        return shiftService.listShifts()
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun createShift(@Valid @RequestBody req: CreateShiftRequest): ShiftCreationResponse {
        permissionChecker.requirePermission("SHIFT_WRITE")
        return shiftService.createShift(req, permissionChecker.currentPrincipal())
    }

    @PostMapping("/assignments")
    @ResponseStatus(HttpStatus.CREATED)
    fun assignShift(@Valid @RequestBody req: AssignShiftRequest): ShiftAssignmentEntity {
        permissionChecker.requirePermission("SHIFT_ASSIGN")
        return shiftService.assignShift(req, permissionChecker.currentPrincipal())
    }

    @GetMapping("/resolve/{employeeId}")
    fun resolveForEmployee(
        @PathVariable employeeId: UUID,
        @RequestParam date: LocalDate
    ): ShiftEntity {
        permissionChecker.requirePermission("SHIFT_READ")
        return shiftService.resolveShiftForEmployee(employeeId, date)
    }
}

