package com.company.hrms.identity

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import java.time.Instant
import java.util.UUID

interface UserRepository : JpaRepository<UserEntity, UUID> {
    fun findByEmailIgnoreCase(email: String): UserEntity?
    fun existsByEmailIgnoreCase(email: String): Boolean
    fun findByEmployeeId(employeeId: UUID): UserEntity?
}

interface RoleRepository : JpaRepository<RoleEntity, UUID> {
    fun findByCode(code: String): RoleEntity?
}

interface PermissionRepository : JpaRepository<PermissionEntity, UUID> {
    fun findByCode(code: String): PermissionEntity?
}

interface RolePermissionRepository : JpaRepository<RolePermissionEntity, UUID> {
    fun findByRoleId(roleId: UUID): List<RolePermissionEntity>
    fun findByRoleIdIn(roleIds: Collection<UUID>): List<RolePermissionEntity>
    fun findByRoleIdAndPermissionId(roleId: UUID, permissionId: UUID): RolePermissionEntity?
}

interface UserRoleRepository : JpaRepository<UserRoleEntity, UUID> {
    fun findByUserId(userId: UUID): List<UserRoleEntity>
    fun findByRoleCode(roleCode: String): List<UserRoleEntity>
    fun deleteByUserId(userId: UUID)
}

interface RefreshTokenRepository : JpaRepository<RefreshTokenEntity, UUID> {
    fun findByTokenHash(tokenHash: String): RefreshTokenEntity?

    @Modifying
    @Query("UPDATE RefreshTokenEntity r SET r.revokedAt = :now WHERE r.familyId = :familyId AND r.revokedAt IS NULL")
    fun revokeFamily(familyId: UUID, now: Instant)

    @Modifying
    @Query("UPDATE RefreshTokenEntity r SET r.revokedAt = :now WHERE r.userId = :userId AND r.revokedAt IS NULL")
    fun revokeAllForUser(userId: UUID, now: Instant)
}

