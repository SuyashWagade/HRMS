package com.company.hrms.employee

import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import java.util.UUID

interface EmployeeRepository : JpaRepository<EmployeeEntity, UUID> {
    fun existsByCompanyIdAndWorkEmailIgnoreCase(companyId: UUID, workEmail: String): Boolean
    fun findByIdIn(ids: Collection<UUID>, pageable: Pageable): Page<EmployeeEntity>
    fun findByReportingManagerIdOrId(reportingManagerId: UUID, selfId: UUID, pageable: Pageable): Page<EmployeeEntity>
    fun findByDepartmentId(departmentId: UUID, pageable: Pageable): Page<EmployeeEntity>
    fun findByBranchId(branchId: UUID, pageable: Pageable): Page<EmployeeEntity>

    @Query(value = "SELECT nextval('employee_code_seq')", nativeQuery = true)
    fun nextEmployeeCodeSequence(): Long
}

interface EmployeeHistoryRepository : JpaRepository<EmployeeHistoryEntity, UUID> {
    fun findByEmployeeIdOrderByEffectiveDateDescCreatedAtDesc(employeeId: UUID): List<EmployeeHistoryEntity>
}

