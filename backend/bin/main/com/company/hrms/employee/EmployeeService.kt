package com.company.hrms.employee

import com.company.hrms.audit.AuditService
import com.company.hrms.common.*
import com.company.hrms.identity.*
import com.company.hrms.organization.CompanyRepository
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

data class EmployeeDto(
    val id: UUID,
    val employeeCode: String,
    val firstName: String,
    val middleName: String?,
    val lastName: String,
    val workEmail: String,
    val personalEmail: String?,
    val phoneNumber: String,
    val dateOfBirth: LocalDate?,
    val gender: String?,
    val branchId: UUID,
    val departmentId: UUID,
    val designationId: UUID,
    val reportingManagerId: UUID?,
    val employmentType: EmploymentType,
    val status: EmployeeStatus,
    val dateOfJoining: LocalDate,
    val probationEndDate: LocalDate?,
    val confirmationDate: LocalDate?,
    val resignationDate: LocalDate?,
    val exitDate: LocalDate?,
    val emergencyContactName: String?,
    val emergencyContactRelation: String?,
    val emergencyContactPhone: String?,
    val sensitive: MaskedSensitiveDto? = null
)

data class MaskedSensitiveDto(
    val bankName: String?,
    val bankIfsc: String?,
    val bankAccountMasked: String?,
    val panMasked: String?,
    val uanMasked: String?,
    val esicMasked: String?
)

data class CreateEmployeeRequest(
    val firstName: String,
    val middleName: String? = null,
    val lastName: String,
    val workEmail: String,
    val personalEmail: String? = null,
    val phoneNumber: String,
    val dateOfBirth: LocalDate? = null,
    val gender: String? = null,
    val branchId: UUID,
    val departmentId: UUID,
    val designationId: UUID,
    val reportingManagerId: UUID? = null,
    val employmentType: EmploymentType,
    val status: EmployeeStatus = EmployeeStatus.PROBATION,
    val dateOfJoining: LocalDate,
    val probationEndDate: LocalDate? = null,
    val emergencyContactName: String? = null,
    val emergencyContactRelation: String? = null,
    val emergencyContactPhone: String? = null,
    val initialPassword: String? = null
)

data class UpdateEmployeeRequest(
    val firstName: String,
    val middleName: String? = null,
    val lastName: String,
    val personalEmail: String? = null,
    val phoneNumber: String,
    val branchId: UUID,
    val departmentId: UUID,
    val designationId: UUID,
    val reportingManagerId: UUID? = null,
    val employmentType: EmploymentType,
    val emergencyContactName: String? = null,
    val emergencyContactRelation: String? = null,
    val emergencyContactPhone: String? = null,
    val remarks: String? = null
)

data class ChangeEmployeeStatusRequest(
    val newStatus: EmployeeStatus,
    val effectiveDate: LocalDate,
    val remarks: String? = null
)

data class UpdateSensitiveRequest(
    val bankName: String? = null,
    val bankIfsc: String? = null,
    val bankAccountNumber: String? = null,
    val pan: String? = null,
    val uan: String? = null,
    val esicNumber: String? = null
)

@Service
class EmployeeService(
    private val employeeRepository: EmployeeRepository,
    private val employeeHistoryRepository: EmployeeHistoryRepository,
    private val companyRepository: CompanyRepository,
    private val userRepository: UserRepository,
    private val roleRepository: RoleRepository,
    private val userRoleRepository: UserRoleRepository,
    private val passwordEncoder: PasswordEncoder,
    private val encryptionService: FieldEncryptionService,
    private val permissionChecker: PermissionChecker,
    private val auditService: AuditService,
    private val clock: Clock
) {
    @Transactional(readOnly = true)
    fun listEmployees(pageable: Pageable): Page<EmployeeDto> {
        val scope = permissionChecker.requirePermission("EMPLOYEE_READ")
        val principal = permissionChecker.currentPrincipal()
        val selfEmp = principal.employeeId?.let { employeeRepository.findById(it).orElse(null) }

        val page = when (scope) {
            DataScope.COMPANY -> employeeRepository.findAll(pageable)
            DataScope.BRANCH -> {
                val branchId = selfEmp?.branchId ?: return Page.empty(pageable)
                employeeRepository.findByBranchId(branchId, pageable)
            }
            DataScope.DEPT -> {
                val deptId = selfEmp?.departmentId ?: return Page.empty(pageable)
                employeeRepository.findByDepartmentId(deptId, pageable)
            }
            DataScope.TEAM -> {
                val empId = selfEmp?.id ?: return Page.empty(pageable)
                employeeRepository.findByReportingManagerIdOrId(empId, empId, pageable)
            }
            DataScope.SELF -> {
                val empId = selfEmp?.id ?: return Page.empty(pageable)
                employeeRepository.findByIdIn(listOf(empId), pageable)
            }
        }
        return page.map { toDto(it, includeSensitive = false) }
    }

    @Transactional(readOnly = true)
    fun getEmployee(id: UUID): EmployeeDto {
        val scope = permissionChecker.requirePermission("EMPLOYEE_READ")
        val principal = permissionChecker.currentPrincipal()
        val target = employeeRepository.findById(id)
            .orElseThrow { NotFoundException("EMPLOYEE_NOT_FOUND", "Employee not found") }

        assertInScope(principal, scope, target)

        val canSeeSensitive = runCatching {
            val sensScope = permissionChecker.requirePermission("EMPLOYEE_SENSITIVE_READ")
            isInScope(principal, sensScope, target)
        }.getOrDefault(false)

        return toDto(target, includeSensitive = canSeeSensitive)
    }

    @Transactional
    fun createEmployee(req: CreateEmployeeRequest): EmployeeDto {
        permissionChecker.requirePermission("EMPLOYEE_CREATE")
        val actor = permissionChecker.currentPrincipal()
        val company = companyRepository.findAll().firstOrNull()
            ?: throw NotFoundException("COMPANY_NOT_FOUND", "Company not configured")

        val normalizedEmail = req.workEmail.trim().lowercase()
        if (employeeRepository.existsByCompanyIdAndWorkEmailIgnoreCase(company.id, normalizedEmail)) {
            throw ConflictException("DUPLICATE_EMAIL", "Work email $normalizedEmail already exists")
        }

        val seq = employeeRepository.nextEmployeeCodeSequence()
        val code = "EMP-%04d".format(seq)
        val now = Instant.now(clock)

        val saved = employeeRepository.save(
            EmployeeEntity(
                companyId = company.id,
                employeeCode = code,
                firstName = req.firstName.trim(),
                middleName = req.middleName?.trim(),
                lastName = req.lastName.trim(),
                workEmail = normalizedEmail,
                personalEmail = req.personalEmail?.trim()?.lowercase(),
                phoneNumber = req.phoneNumber.trim(),
                dateOfBirth = req.dateOfBirth,
                gender = req.gender?.trim(),
                branchId = req.branchId,
                departmentId = req.departmentId,
                designationId = req.designationId,
                reportingManagerId = req.reportingManagerId,
                employmentType = req.employmentType,
                status = req.status,
                dateOfJoining = req.dateOfJoining,
                probationEndDate = req.probationEndDate,
                emergencyContactName = req.emergencyContactName?.trim(),
                emergencyContactRelation = req.emergencyContactRelation?.trim(),
                emergencyContactPhone = req.emergencyContactPhone?.trim(),
                createdAt = now,
                updatedAt = now
            )
        )

        employeeHistoryRepository.save(
            EmployeeHistoryEntity(
                employeeId = saved.id,
                eventType = "HIRED",
                effectiveDate = req.dateOfJoining,
                newStatus = saved.status.name,
                newDepartmentId = saved.departmentId,
                newDesignationId = saved.designationId,
                newManagerId = saved.reportingManagerId,
                remarks = "Initial onboarding",
                changedByUserId = actor.userId,
                createdAt = now
            )
        )

        if (!req.initialPassword.isNullOrBlank()) {
            if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
                throw ConflictException("DUPLICATE_USER_EMAIL", "Login account already exists for $normalizedEmail")
            }
            val empRole = roleRepository.findByCode("EMPLOYEE")
                ?: throw NotFoundException("ROLE_NOT_FOUND", "EMPLOYEE role not found")
            val user = userRepository.save(
                UserEntity(
                    email = normalizedEmail,
                    passwordHash = passwordEncoder.encode(req.initialPassword),
                    employeeId = saved.id,
                    createdAt = now,
                    updatedAt = now,
                    passwordChangedAt = now
                )
            )
            userRoleRepository.save(
                UserRoleEntity(user = user, role = empRole, assignedBy = actor.userId, createdAt = now)
            )
        }

        auditService.record(
            actorUserId = actor.userId,
            actorEmail = actor.email,
            action = "EMPLOYEE_CREATED",
            module = "EMPLOYEE",
            entityType = "EMPLOYEE",
            entityId = saved.id.toString(),
            metadata = mapOf("employeeCode" to saved.employeeCode, "status" to saved.status.name)
        )

        return toDto(saved, includeSensitive = false)
    }

    @Transactional
    fun updateEmployee(id: UUID, req: UpdateEmployeeRequest): EmployeeDto {
        val scope = permissionChecker.requirePermission("EMPLOYEE_UPDATE")
        val actor = permissionChecker.currentPrincipal()
        val emp = employeeRepository.findById(id)
            .orElseThrow { NotFoundException("EMPLOYEE_NOT_FOUND", "Employee not found") }
        assertInScope(actor, scope, emp)

        val now = Instant.now(clock)
        val prevDept = emp.departmentId
        val prevDesig = emp.designationId
        val prevMgr = emp.reportingManagerId

        emp.firstName = req.firstName.trim()
        emp.middleName = req.middleName?.trim()
        emp.lastName = req.lastName.trim()
        emp.personalEmail = req.personalEmail?.trim()?.lowercase()
        emp.phoneNumber = req.phoneNumber.trim()
        emp.branchId = req.branchId
        emp.departmentId = req.departmentId
        emp.designationId = req.designationId
        emp.reportingManagerId = req.reportingManagerId
        emp.employmentType = req.employmentType
        emp.emergencyContactName = req.emergencyContactName?.trim()
        emp.emergencyContactRelation = req.emergencyContactRelation?.trim()
        emp.emergencyContactPhone = req.emergencyContactPhone?.trim()
        emp.updatedAt = now

        val saved = employeeRepository.save(emp)

        if (prevDept != saved.departmentId || prevDesig != saved.designationId || prevMgr != saved.reportingManagerId) {
            employeeHistoryRepository.save(
                EmployeeHistoryEntity(
                    employeeId = saved.id,
                    eventType = "TRANSFER_OR_PROMOTION",
                    effectiveDate = LocalDate.now(clock),
                    previousDepartmentId = prevDept,
                    newDepartmentId = saved.departmentId,
                    previousDesignationId = prevDesig,
                    newDesignationId = saved.designationId,
                    previousManagerId = prevMgr,
                    newManagerId = saved.reportingManagerId,
                    remarks = req.remarks,
                    changedByUserId = actor.userId,
                    createdAt = now
                )
            )
        }

        auditService.record(
            actorUserId = actor.userId,
            actorEmail = actor.email,
            action = "EMPLOYEE_UPDATED",
            module = "EMPLOYEE",
            entityType = "EMPLOYEE",
            entityId = saved.id.toString()
        )

        return toDto(saved, includeSensitive = false)
    }

    @Transactional
    fun changeStatus(id: UUID, req: ChangeEmployeeStatusRequest): EmployeeDto {
        val scope = permissionChecker.requirePermission("EMPLOYEE_STATUS_CHANGE")
        val actor = permissionChecker.currentPrincipal()
        val emp = employeeRepository.findById(id)
            .orElseThrow { NotFoundException("EMPLOYEE_NOT_FOUND", "Employee not found") }
        assertInScope(actor, scope, emp)

        val now = Instant.now(clock)
        val prevStatus = emp.status
        emp.status = req.newStatus
        when (req.newStatus) {
            EmployeeStatus.CONFIRMED -> emp.confirmationDate = req.effectiveDate
            EmployeeStatus.NOTICE_PERIOD -> emp.resignationDate = req.effectiveDate
            EmployeeStatus.RESIGNED, EmployeeStatus.TERMINATED -> emp.exitDate = req.effectiveDate
            else -> {}
        }
        emp.updatedAt = now
        val saved = employeeRepository.save(emp)

        employeeHistoryRepository.save(
            EmployeeHistoryEntity(
                employeeId = saved.id,
                eventType = "STATUS_CHANGE",
                effectiveDate = req.effectiveDate,
                previousStatus = prevStatus.name,
                newStatus = saved.status.name,
                remarks = req.remarks,
                changedByUserId = actor.userId,
                createdAt = now
            )
        )

        auditService.record(
            actorUserId = actor.userId,
            actorEmail = actor.email,
            action = "EMPLOYEE_STATUS_CHANGED",
            module = "EMPLOYEE",
            entityType = "EMPLOYEE",
            entityId = saved.id.toString(),
            metadata = mapOf("from" to prevStatus.name, "to" to saved.status.name)
        )

        return toDto(saved, includeSensitive = false)
    }

    @Transactional
    fun updateSensitive(id: UUID, req: UpdateSensitiveRequest): EmployeeDto {
        val scope = permissionChecker.requirePermission("EMPLOYEE_SENSITIVE_WRITE")
        val actor = permissionChecker.currentPrincipal()
        val emp = employeeRepository.findById(id)
            .orElseThrow { NotFoundException("EMPLOYEE_NOT_FOUND", "Employee not found") }
        assertInScope(actor, scope, emp)

        if (!req.bankName.isNullOrBlank()) emp.bankName = req.bankName.trim()
        if (!req.bankIfsc.isNullOrBlank()) emp.bankIfsc = req.bankIfsc.trim().uppercase()
        if (!req.bankAccountNumber.isNullOrBlank()) {
            emp.bankAccountNumberEnc = encryptionService.encrypt(req.bankAccountNumber.trim())
        }
        if (!req.pan.isNullOrBlank()) emp.panEnc = encryptionService.encrypt(req.pan.trim().uppercase())
        if (!req.uan.isNullOrBlank()) emp.uanEnc = encryptionService.encrypt(req.uan.trim())
        if (!req.esicNumber.isNullOrBlank()) emp.esicNumberEnc = encryptionService.encrypt(req.esicNumber.trim())
        emp.updatedAt = Instant.now(clock)

        val saved = employeeRepository.save(emp)
        auditService.record(
            actorUserId = actor.userId,
            actorEmail = actor.email,
            action = "EMPLOYEE_SENSITIVE_UPDATED",
            module = "EMPLOYEE",
            entityType = "EMPLOYEE",
            entityId = saved.id.toString()
        )
        return toDto(saved, includeSensitive = true)
    }

    @Transactional(readOnly = true)
    fun getHistory(id: UUID): List<EmployeeHistoryEntity> {
        val scope = permissionChecker.requirePermission("EMPLOYEE_READ")
        val actor = permissionChecker.currentPrincipal()
        val emp = employeeRepository.findById(id)
            .orElseThrow { NotFoundException("EMPLOYEE_NOT_FOUND", "Employee not found") }
        assertInScope(actor, scope, emp)
        return employeeHistoryRepository.findByEmployeeIdOrderByEffectiveDateDescCreatedAtDesc(id)
    }

    private fun assertInScope(actor: UserPrincipal, scope: DataScope, target: EmployeeEntity) {
        if (!isInScope(actor, scope, target)) {
            throw ForbiddenException("OUT_OF_SCOPE", "Target employee is outside your $scope scope")
        }
    }

    private fun isInScope(actor: UserPrincipal, scope: DataScope, target: EmployeeEntity): Boolean {
        if (scope == DataScope.COMPANY) return true
        val selfId = actor.employeeId ?: return false
        if (target.id == selfId) return true
        if (scope == DataScope.SELF) return false

        val selfEmp = employeeRepository.findById(selfId).orElse(null) ?: return false
        return when (scope) {
            DataScope.TEAM -> target.reportingManagerId == selfEmp.id
            DataScope.DEPT -> target.departmentId == selfEmp.departmentId
            DataScope.BRANCH -> target.branchId == selfEmp.branchId
            DataScope.COMPANY -> true
            DataScope.SELF -> false
        }
    }

    private fun toDto(emp: EmployeeEntity, includeSensitive: Boolean): EmployeeDto {
        val sensitive = if (includeSensitive) {
            MaskedSensitiveDto(
                bankName = emp.bankName,
                bankIfsc = emp.bankIfsc,
                bankAccountMasked = encryptionService.maskLastFour(encryptionService.decrypt(emp.bankAccountNumberEnc)),
                panMasked = encryptionService.maskLastFour(encryptionService.decrypt(emp.panEnc)),
                uanMasked = encryptionService.maskLastFour(encryptionService.decrypt(emp.uanEnc)),
                esicMasked = encryptionService.maskLastFour(encryptionService.decrypt(emp.esicNumberEnc))
            )
        } else null

        return EmployeeDto(
            id = emp.id,
            employeeCode = emp.employeeCode,
            firstName = emp.firstName,
            middleName = emp.middleName,
            lastName = emp.lastName,
            workEmail = emp.workEmail,
            personalEmail = emp.personalEmail,
            phoneNumber = emp.phoneNumber,
            dateOfBirth = emp.dateOfBirth,
            gender = emp.gender,
            branchId = emp.branchId,
            departmentId = emp.departmentId,
            designationId = emp.designationId,
            reportingManagerId = emp.reportingManagerId,
            employmentType = emp.employmentType,
            status = emp.status,
            dateOfJoining = emp.dateOfJoining,
            probationEndDate = emp.probationEndDate,
            confirmationDate = emp.confirmationDate,
            resignationDate = emp.resignationDate,
            exitDate = emp.exitDate,
            emergencyContactName = emp.emergencyContactName,
            emergencyContactRelation = emp.emergencyContactRelation,
            emergencyContactPhone = emp.emergencyContactPhone,
            sensitive = sensitive
        )
    }
}

