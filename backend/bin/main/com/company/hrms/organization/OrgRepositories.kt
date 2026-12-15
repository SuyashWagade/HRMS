package com.company.hrms.organization

import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

interface CompanyRepository : JpaRepository<CompanyEntity, UUID>
interface BranchRepository : JpaRepository<BranchEntity, UUID> {
    fun findByIsActiveTrueOrderByNameAsc(): List<BranchEntity>
}
interface DepartmentRepository : JpaRepository<DepartmentEntity, UUID> {
    fun findByIsActiveTrueOrderByNameAsc(): List<DepartmentEntity>
}
interface DesignationRepository : JpaRepository<DesignationEntity, UUID> {
    fun findByIsActiveTrueOrderByLevelRankAscNameAsc(): List<DesignationEntity>
}

