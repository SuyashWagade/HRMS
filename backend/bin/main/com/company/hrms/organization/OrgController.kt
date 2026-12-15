package com.company.hrms.organization

import com.company.hrms.audit.AuditService
import com.company.hrms.common.NotFoundException
import com.company.hrms.identity.PermissionChecker
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.*
import java.util.UUID

data class CreateBranchRequest(
    @field:NotBlank val code: String,
    @field:NotBlank val name: String,
    @field:NotBlank val stateName: String,
    @field:NotBlank val city: String,
    val timezone: String = "Asia/Kolkata",
    val address: String? = null
)

data class CreateDepartmentRequest(
    @field:NotBlank val code: String,
    @field:NotBlank val name: String,
    val parentDepartmentId: UUID? = null
)

data class CreateDesignationRequest(
    @field:NotBlank val code: String,
    @field:NotBlank val name: String,
    val levelRank: Int = 1
)

@RestController
@RequestMapping("/api/v1/organization")
class OrgController(
    private val companyRepository: CompanyRepository,
    private val branchRepository: BranchRepository,
    private val departmentRepository: DepartmentRepository,
    private val designationRepository: DesignationRepository,
    private val permissionChecker: PermissionChecker,
    private val auditService: AuditService
) {
    @GetMapping("/company")
    fun getCompany(): CompanyEntity {
        permissionChecker.requirePermission("COMPANY_SETTINGS_READ")
        return companyRepository.findAll().firstOrNull()
            ?: throw NotFoundException("COMPANY_NOT_FOUND", "Company configuration not found")
    }

    @GetMapping("/branches")
    fun listBranches(): List<BranchEntity> {
        permissionChecker.requirePermission("COMPANY_SETTINGS_READ")
        return branchRepository.findByIsActiveTrueOrderByNameAsc()
    }

    @PostMapping("/branches")
    @ResponseStatus(HttpStatus.CREATED)
    fun createBranch(@Valid @RequestBody req: CreateBranchRequest): BranchEntity {
        permissionChecker.requirePermission("COMPANY_SETTINGS_WRITE")
        val actor = permissionChecker.currentPrincipal()
        val company = getCompany()
        val saved = branchRepository.save(
            BranchEntity(
                companyId = company.id,
                code = req.code.trim().uppercase(),
                name = req.name.trim(),
                stateName = req.stateName.trim(),
                city = req.city.trim(),
                timezone = req.timezone.trim(),
                address = req.address?.trim()
            )
        )
        auditService.record(actor.userId, actor.email, "BRANCH_CREATED", "ORGANIZATION", "BRANCH", saved.id.toString())
        return saved
    }

    @GetMapping("/departments")
    fun listDepartments(): List<DepartmentEntity> {
        permissionChecker.requirePermission("COMPANY_SETTINGS_READ")
        return departmentRepository.findByIsActiveTrueOrderByNameAsc()
    }

    @PostMapping("/departments")
    @ResponseStatus(HttpStatus.CREATED)
    fun createDepartment(@Valid @RequestBody req: CreateDepartmentRequest): DepartmentEntity {
        permissionChecker.requirePermission("COMPANY_SETTINGS_WRITE")
        val actor = permissionChecker.currentPrincipal()
        val company = getCompany()
        val saved = departmentRepository.save(
            DepartmentEntity(
                companyId = company.id,
                code = req.code.trim().uppercase(),
                name = req.name.trim(),
                parentDepartmentId = req.parentDepartmentId
            )
        )
        auditService.record(actor.userId, actor.email, "DEPARTMENT_CREATED", "ORGANIZATION", "DEPARTMENT", saved.id.toString())
        return saved
    }

    @GetMapping("/designations")
    fun listDesignations(): List<DesignationEntity> {
        permissionChecker.requirePermission("COMPANY_SETTINGS_READ")
        return designationRepository.findByIsActiveTrueOrderByLevelRankAscNameAsc()
    }

    @PostMapping("/designations")
    @ResponseStatus(HttpStatus.CREATED)
    fun createDesignation(@Valid @RequestBody req: CreateDesignationRequest): DesignationEntity {
        permissionChecker.requirePermission("COMPANY_SETTINGS_WRITE")
        val actor = permissionChecker.currentPrincipal()
        val company = getCompany()
        val saved = designationRepository.save(
            DesignationEntity(
                companyId = company.id,
                code = req.code.trim().uppercase(),
                name = req.name.trim(),
                levelRank = req.levelRank
            )
        )
        auditService.record(actor.userId, actor.email, "DESIGNATION_CREATED", "ORGANIZATION", "DESIGNATION", saved.id.toString())
        return saved
    }
}

