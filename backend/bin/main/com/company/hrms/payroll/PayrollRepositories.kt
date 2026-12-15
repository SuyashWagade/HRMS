package com.company.hrms.payroll

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import java.time.LocalDate
import java.util.UUID

interface StatutoryRuleRepository : JpaRepository<StatutoryRuleEntity, UUID> {
    @Query(
        """
        SELECT r FROM StatutoryRuleEntity r
        WHERE r.companyId = :companyId
          AND r.ruleCode = :ruleCode
          AND r.effectiveFrom <= :date
          AND (r.effectiveTo IS NULL OR r.effectiveTo >= :date)
        ORDER BY r.effectiveFrom DESC
        """
    )
    fun findEffectiveRule(companyId: UUID, ruleCode: String, date: LocalDate): List<StatutoryRuleEntity>
}

interface EmployeeSalaryComponentRepository : JpaRepository<EmployeeSalaryComponentEntity, UUID> {
    @Query(
        """
        SELECT c FROM EmployeeSalaryComponentEntity c
        WHERE c.employeeId = :employeeId
          AND c.effectiveFrom <= :date
          AND (c.effectiveTo IS NULL OR c.effectiveTo >= :date)
        ORDER BY c.effectiveFrom DESC
        """
    )
    fun findEffectiveForEmployee(employeeId: UUID, date: LocalDate): List<EmployeeSalaryComponentEntity>
}

interface PayrollRunRepository : JpaRepository<PayrollRunEntity, UUID> {
    fun findByCompanyIdAndYearAndMonth(companyId: UUID, year: Int, month: Short): PayrollRunEntity?
    fun findAllByOrderByYearDescMonthDesc(): List<PayrollRunEntity>
}

interface PayrollEntryRepository : JpaRepository<PayrollEntryEntity, UUID> {
    fun findByPayrollRunIdOrderByEmployeeIdAsc(payrollRunId: UUID): List<PayrollEntryEntity>
    fun deleteByPayrollRunId(payrollRunId: UUID)
}

interface PayslipRepository : JpaRepository<PayslipEntity, UUID> {
    fun findByEmployeeIdOrderByYearDescMonthDesc(employeeId: UUID): List<PayslipEntity>
}

