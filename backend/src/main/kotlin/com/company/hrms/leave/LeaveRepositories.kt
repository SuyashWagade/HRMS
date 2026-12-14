package com.company.hrms.leave

import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import java.time.LocalDate
import java.util.UUID

interface LeaveTypeRepository : JpaRepository<LeaveTypeEntity, UUID> {
    fun findByIsActiveTrueOrderByCodeAsc(): List<LeaveTypeEntity>
    fun findByCompanyIdAndCode(companyId: UUID, code: String): LeaveTypeEntity?
}

interface LeavePolicyRepository : JpaRepository<LeavePolicyEntity, UUID> {
    fun findFirstByLeaveTypeIdAndIsActiveTrueOrderByEffectiveFromDesc(leaveTypeId: UUID): LeavePolicyEntity?
    fun findByIsActiveTrue(): List<LeavePolicyEntity>
}

interface EmployeeLeaveBalanceRepository : JpaRepository<EmployeeLeaveBalanceEntity, UUID> {
    fun findByEmployeeIdAndLeaveYearOrderByLeaveTypeIdAsc(employeeId: UUID, leaveYear: Int): List<EmployeeLeaveBalanceEntity>

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM EmployeeLeaveBalanceEntity b WHERE b.employeeId = :employeeId AND b.leaveTypeId = :leaveTypeId AND b.leaveYear = :leaveYear")
    fun findForUpdate(employeeId: UUID, leaveTypeId: UUID, leaveYear: Int): EmployeeLeaveBalanceEntity?
}

interface LeaveTransactionRepository : JpaRepository<LeaveTransactionEntity, UUID> {
    fun findByEmployeeIdAndLeaveYearOrderByCreatedAtDesc(employeeId: UUID, leaveYear: Int): List<LeaveTransactionEntity>
    fun findByEmployeeIdAndLeaveTypeIdAndLeaveYearOrderByCreatedAtAsc(
        employeeId: UUID,
        leaveTypeId: UUID,
        leaveYear: Int
    ): List<LeaveTransactionEntity>
}

interface LeaveRequestRepository : JpaRepository<LeaveRequestEntity, UUID> {
    fun findByEmployeeIdOrderByCreatedAtDesc(employeeId: UUID): List<LeaveRequestEntity>

    @Query(
        """
        SELECT COUNT(r) > 0 FROM LeaveRequestEntity r
        WHERE r.employeeId = :employeeId
          AND r.status IN ('PENDING', 'APPROVED')
          AND r.startDate <= :endDate
          AND r.endDate >= :startDate
        """
    )
    fun existsOverlapping(employeeId: UUID, startDate: LocalDate, endDate: LocalDate): Boolean

    @Query(
        """
        SELECT COUNT(r) > 0 FROM LeaveRequestEntity r
        WHERE r.employeeId = :employeeId
          AND r.status = 'APPROVED'
          AND :date BETWEEN r.startDate AND r.endDate
        """
    )
    fun existsApprovedLeaveOnDate(employeeId: UUID, date: LocalDate): Boolean
}

