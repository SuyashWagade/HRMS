package com.company.hrms.shift

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import java.time.LocalDate
import java.util.UUID

interface ShiftRepository : JpaRepository<ShiftEntity, UUID> {
    fun findByIsActiveTrueOrderByCodeAsc(): List<ShiftEntity>
    fun findByCompanyIdAndCode(companyId: UUID, code: String): ShiftEntity?
}

interface ShiftAssignmentRepository : JpaRepository<ShiftAssignmentEntity, UUID> {
    @Query(
        """
        SELECT sa FROM ShiftAssignmentEntity sa
        WHERE sa.employeeId = :employeeId
          AND sa.effectiveFrom <= :date
          AND (sa.effectiveTo IS NULL OR sa.effectiveTo >= :date)
        ORDER BY sa.effectiveFrom DESC
        """
    )
    fun findActiveForEmployee(employeeId: UUID, date: LocalDate): List<ShiftAssignmentEntity>

    @Query(
        """
        SELECT sa FROM ShiftAssignmentEntity sa
        WHERE sa.departmentId = :departmentId
          AND sa.effectiveFrom <= :date
          AND (sa.effectiveTo IS NULL OR sa.effectiveTo >= :date)
        ORDER BY sa.effectiveFrom DESC
        """
    )
    fun findActiveForDepartment(departmentId: UUID, date: LocalDate): List<ShiftAssignmentEntity>
}

interface HolidayCalendarRepository : JpaRepository<HolidayCalendarEntity, UUID> {
    fun findByYearOrderByNameAsc(year: Int): List<HolidayCalendarEntity>
    fun findByBranchIdAndYear(branchId: UUID, year: Int): List<HolidayCalendarEntity>
    fun findByIsDefaultTrueAndYear(year: Int): List<HolidayCalendarEntity>
}

interface HolidayRepository : JpaRepository<HolidayEntity, UUID> {
    fun findByCalendarIdOrderByHolidayDateAsc(calendarId: UUID): List<HolidayEntity>
    fun findByCalendarIdInAndHolidayDate(calendarIds: Collection<UUID>, date: LocalDate): List<HolidayEntity>
}

