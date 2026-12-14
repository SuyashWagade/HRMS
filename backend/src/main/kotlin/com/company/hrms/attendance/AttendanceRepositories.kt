package com.company.hrms.attendance

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import java.time.LocalDate
import java.util.UUID

interface AttendancePolicyRepository : JpaRepository<AttendancePolicyEntity, UUID> {
    @Query(
        """
        SELECT p FROM AttendancePolicyEntity p
        WHERE p.companyId = :companyId
          AND p.isActive = true
          AND p.effectiveFrom <= :date
          AND (p.effectiveTo IS NULL OR p.effectiveTo >= :date)
        ORDER BY p.effectiveFrom DESC
        """
    )
    fun findActivePolicy(companyId: UUID, date: LocalDate): List<AttendancePolicyEntity>
}

interface AttendancePunchRepository : JpaRepository<AttendancePunchEntity, UUID> {
    fun findByClientEventId(clientEventId: UUID): AttendancePunchEntity?
    fun findByEmployeeIdAndBusinessDateOrderByServerTimeAsc(employeeId: UUID, businessDate: LocalDate): List<AttendancePunchEntity>
}

interface AttendanceDailyRepository : JpaRepository<AttendanceDailyEntity, UUID> {
    fun findByEmployeeIdAndBusinessDate(employeeId: UUID, businessDate: LocalDate): AttendanceDailyEntity?
    fun findByEmployeeIdAndBusinessDateBetweenOrderByBusinessDateDesc(
        employeeId: UUID,
        from: LocalDate,
        to: LocalDate
    ): List<AttendanceDailyEntity>

    fun findByBusinessDateAndEmployeeIdInOrderByEmployeeIdAsc(
        businessDate: LocalDate,
        employeeIds: Collection<UUID>
    ): List<AttendanceDailyEntity>

    fun findByBusinessDateOrderByEmployeeIdAsc(businessDate: LocalDate): List<AttendanceDailyEntity>
}

interface AttendanceBreakRepository : JpaRepository<AttendanceBreakEntity, UUID> {
    fun findByEmployeeIdAndBusinessDateOrderByOutTimeAsc(employeeId: UUID, businessDate: LocalDate): List<AttendanceBreakEntity>
}

interface OutsideMovementRepository : JpaRepository<OutsideMovementEntity, UUID> {
    fun findByEmployeeIdAndBusinessDateOrderByOutTimeAsc(employeeId: UUID, businessDate: LocalDate): List<OutsideMovementEntity>
}

interface AttendanceRegularizationRepository : JpaRepository<AttendanceRegularizationEntity, UUID> {
    fun findByEmployeeIdOrderByCreatedAtDesc(employeeId: UUID): List<AttendanceRegularizationEntity>
}

interface AttendanceAuditLogRepository : JpaRepository<AttendanceAuditLogEntity, UUID> {
    fun findByDailyIdOrderByCreatedAtDesc(dailyId: UUID): List<AttendanceAuditLogEntity>
}

