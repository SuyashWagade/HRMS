package com.company.hrms.identity

import com.company.hrms.audit.AuditService
import com.company.hrms.common.NotFoundException
import jakarta.validation.Valid
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.NotNull
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.*
import java.time.Clock
import java.time.Instant
import java.util.UUID

data class RolePermissionDto(
    val permissionCode: String,
    val module: String,
    val action: String,
    val description: String,
    val scope: DataScope
)

data class RoleMatrixDto(
    val id: UUID,
    val code: String,
    val name: String,
    val description: String?,
    val permissions: List<RolePermissionDto>
)

data class UpdateRolePermissionRequest(
    @field:NotNull val scope: DataScope?
)

data class AssignUserRolesRequest(
    @field:NotEmpty val roleCodes: Set<String>
)

@RestController
@RequestMapping("/api/v1/rbac")
class RbacController(
    private val roleRepository: RoleRepository,
    private val permissionRepository: PermissionRepository,
    private val rolePermissionRepository: RolePermissionRepository,
    private val userRepository: UserRepository,
    private val userRoleRepository: UserRoleRepository,
    private val permissionChecker: PermissionChecker,
    private val auditService: AuditService,
    private val clock: Clock
) {
    @GetMapping("/roles")
    @Transactional(readOnly = true)
    fun getRolesMatrix(): List<RoleMatrixDto> {
        permissionChecker.requirePermission("RBAC_READ")
        val roles = roleRepository.findAll().sortedBy { it.code }
        return roles.map { role ->
            val perms = rolePermissionRepository.findByRoleId(role.id).map { rp ->
                RolePermissionDto(
                    permissionCode = rp.permission.code,
                    module = rp.permission.module,
                    action = rp.permission.action,
                    description = rp.permission.description,
                    scope = rp.scope
                )
            }.sortedBy { it.permissionCode }
            RoleMatrixDto(
                id = role.id,
                code = role.code,
                name = role.name,
                description = role.description,
                permissions = perms
            )
        }
    }

    @GetMapping("/permissions")
    fun listAllPermissions(): List<PermissionEntity> {
        permissionChecker.requirePermission("RBAC_READ")
        return permissionRepository.findAll().sortedBy { it.code }
    }

    @PutMapping("/roles/{roleCode}/permissions/{permissionCode}")
    @Transactional
    fun updateRolePermission(
        @PathVariable roleCode: String,
        @PathVariable permissionCode: String,
        @Valid @RequestBody req: UpdateRolePermissionRequest
    ): RoleMatrixDto {
        permissionChecker.requirePermission("RBAC_WRITE")
        val actor = permissionChecker.currentPrincipal()
        val role = roleRepository.findByCode(roleCode)
            ?: throw NotFoundException("ROLE_NOT_FOUND", "Role $roleCode not found")
        val perm = permissionRepository.findByCode(permissionCode)
            ?: throw NotFoundException("PERMISSION_NOT_FOUND", "Permission $permissionCode not found")

        val existing = rolePermissionRepository.findByRoleIdAndPermissionId(role.id, perm.id)
        if (req.scope == null) {
            if (existing != null) {
                rolePermissionRepository.delete(existing)
            }
        } else if (existing != null) {
            existing.scope = req.scope
            rolePermissionRepository.save(existing)
        } else {
            rolePermissionRepository.save(
                RolePermissionEntity(
                    role = role,
                    permission = perm,
                    scope = req.scope,
                    createdAt = Instant.now(clock)
                )
            )
        }

        auditService.record(
            actorUserId = actor.userId,
            actorEmail = actor.email,
            action = "ROLE_PERMISSION_UPDATED",
            module = "IDENTITY",
            entityType = "ROLE",
            entityId = role.code,
            metadata = mapOf("permission" to perm.code, "scope" to req.scope?.name)
        )

        return getRolesMatrix().first { it.code == role.code }
    }

    @PutMapping("/users/{userId}/roles")
    @Transactional
    fun assignUserRoles(
        @PathVariable userId: UUID,
        @Valid @RequestBody req: AssignUserRolesRequest
    ): UserSummaryDto {
        permissionChecker.requirePermission("RBAC_WRITE")
        val actor = permissionChecker.currentPrincipal()
        val user = userRepository.findById(userId)
            .orElseThrow { NotFoundException("USER_NOT_FOUND", "User not found") }

        val targetRoles = req.roleCodes.map { code ->
            roleRepository.findByCode(code)
                ?: throw NotFoundException("ROLE_NOT_FOUND", "Role $code not found")
        }

        userRoleRepository.deleteByUserId(user.id)
        val now = Instant.now(clock)
        targetRoles.forEach { role ->
            userRoleRepository.save(
                UserRoleEntity(
                    user = user,
                    role = role,
                    assignedBy = actor.userId,
                    createdAt = now
                )
            )
        }

        auditService.record(
            actorUserId = actor.userId,
            actorEmail = actor.email,
            action = "USER_ROLES_UPDATED",
            module = "IDENTITY",
            entityType = "USER",
            entityId = user.id.toString(),
            metadata = mapOf("roles" to req.roleCodes.sorted())
        )

        return UserSummaryDto(
            userId = user.id,
            email = user.email,
            employeeId = user.employeeId,
            roles = targetRoles.map { it.code }.toSet(),
            permissions = emptyMap()
        )
    }
}

