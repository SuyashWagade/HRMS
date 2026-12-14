package com.company.hrms.shift

import com.company.hrms.common.NotFoundException
import com.company.hrms.identity.PermissionChecker
import com.company.hrms.organization.CompanyRepository
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.*
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

data class CreateHolidayCalendarRequest(
    @field:NotBlank val name: String,
    @field:NotNull val year: Int,
    val branchId: UUID? = null,
    val stateName: String? = null,
    val isDefault: Boolean = false
)

data class AddHolidayRequest(
    @field:NotNull val holidayDate: LocalDate,
    @field:NotBlank val name: String,
    @field:NotNull val holidayType: HolidayType,
    val isOptional: Boolean = false
)

@RestController
@RequestMapping("/api/v1/holidays")
class HolidayController(
    private val calendarRepository: HolidayCalendarRepository,
    private val holidayRepository: HolidayRepository,
    private val companyRepository: CompanyRepository,
    private val permissionChecker: PermissionChecker,
    private val clock: Clock
) {
    @GetMapping("/calendars")
    fun listCalendars(@RequestParam year: Int): List<HolidayCalendarEntity> {
        permissionChecker.requirePermission("HOLIDAY_READ")
        return calendarRepository.findByYearOrderByNameAsc(year)
    }

    @PostMapping("/calendars")
    @ResponseStatus(HttpStatus.CREATED)
    fun createCalendar(@Valid @RequestBody req: CreateHolidayCalendarRequest): HolidayCalendarEntity {
        permissionChecker.requirePermission("HOLIDAY_WRITE")
        val company = companyRepository.findAll().firstOrNull()
            ?: throw NotFoundException("COMPANY_NOT_FOUND", "Company not configured")
        return calendarRepository.save(
            HolidayCalendarEntity(
                companyId = company.id,
                branchId = req.branchId,
                name = req.name.trim(),
                year = req.year,
                stateName = req.stateName?.trim(),
                isDefault = req.isDefault,
                createdAt = Instant.now(clock)
            )
        )
    }

    @GetMapping("/calendars/{calendarId}/items")
    fun listHolidays(@PathVariable calendarId: UUID): List<HolidayEntity> {
        permissionChecker.requirePermission("HOLIDAY_READ")
        return holidayRepository.findByCalendarIdOrderByHolidayDateAsc(calendarId)
    }

    @PostMapping("/calendars/{calendarId}/items")
    @ResponseStatus(HttpStatus.CREATED)
    fun addHoliday(
        @PathVariable calendarId: UUID,
        @Valid @RequestBody req: AddHolidayRequest
    ): HolidayEntity {
        permissionChecker.requirePermission("HOLIDAY_WRITE")
        calendarRepository.findById(calendarId)
            .orElseThrow { NotFoundException("CALENDAR_NOT_FOUND", "Holiday calendar not found") }
        return holidayRepository.save(
            HolidayEntity(
                calendarId = calendarId,
                holidayDate = req.holidayDate,
                name = req.name.trim(),
                holidayType = req.holidayType,
                isOptional = req.isOptional
            )
        )
    }
}

