package com.company.hrms.identity

import com.company.hrms.audit.AuditService
import com.company.hrms.common.ForbiddenException
import com.company.hrms.common.NotFoundException
import com.company.hrms.common.UnauthorizedException
import org.springframework.beans.factory.annotation.Value
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Clock
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Base64
import java.util.UUID

data class AuthTokensResponse(
    val accessToken: String,
    val refreshToken: String,
    val tokenType: String = "Bearer",
    val expiresInSeconds: Long,
    val user: UserSummaryDto
)

data class UserSummaryDto(
    val userId: UUID,
    val email: String,
    val employeeId: UUID?,
    val roles: Set<String>,
    val permissions: Map<String, String>
)

@Service
class AuthService(
    private val userRepository: UserRepository,
    private val userRoleRepository: UserRoleRepository,
    private val rolePermissionRepository: RolePermissionRepository,
    private val refreshTokenRepository: RefreshTokenRepository,
    private val passwordEncoder: PasswordEncoder,
    private val jwtService: JwtService,
    private val auditService: AuditService,
    private val clock: Clock,
    @Value("\${hrms.security.access-token-ttl-minutes:15}") private val accessTtlMinutes: Long,
    @Value("\${hrms.security.refresh-token-ttl-days:14}") private val refreshTtlDays: Long
) {
    private val secureRandom = SecureRandom()

    companion object {
        private const val MAX_FAILED_ATTEMPTS = 5
        private const val LOCK_MINUTES = 15L
    }

    @Transactional
    fun login(email: String, password: String, ipAddress: String?, userAgent: String?): AuthTokensResponse {
        val now = Instant.now(clock)
        val user = userRepository.findByEmailIgnoreCase(email.trim())
            ?: run {
                auditService.record(
                    actorUserId = null,
                    actorEmail = email.trim(),
                    action = "LOGIN_FAILED_UNKNOWN_USER",
                    module = "IDENTITY",
                    entityType = "USER",
                    entityId = email.trim(),
                    ipAddress = ipAddress,
                    userAgent = userAgent
                )
                throw UnauthorizedException("INVALID_CREDENTIALS", "Invalid email or password")
            }

        if (!user.isActive) {
            throw ForbiddenException("ACCOUNT_DISABLED", "User account is disabled")
        }

        if (user.isLocked || (user.lockedUntil != null && user.lockedUntil!!.isAfter(now))) {
            throw ForbiddenException("ACCOUNT_LOCKED", "Account is temporarily locked due to failed login attempts")
        }

        if (!passwordEncoder.matches(password, user.passwordHash)) {
            user.failedLoginAttempts += 1
            if (user.failedLoginAttempts >= MAX_FAILED_ATTEMPTS) {
                user.lockedUntil = now.plus(LOCK_MINUTES, ChronoUnit.MINUTES)
            }
            user.updatedAt = now
            userRepository.save(user)

            auditService.record(
                actorUserId = user.id,
                actorEmail = user.email,
                action = "LOGIN_FAILED_BAD_PASSWORD",
                module = "IDENTITY",
                entityType = "USER",
                entityId = user.id.toString(),
                ipAddress = ipAddress,
                userAgent = userAgent,
                metadata = mapOf("failedAttempts" to user.failedLoginAttempts)
            )
            throw UnauthorizedException("INVALID_CREDENTIALS", "Invalid email or password")
        }

        user.failedLoginAttempts = 0
        user.lockedUntil = null
        user.lastLoginAt = now
        user.updatedAt = now
        userRepository.save(user)

        val principal = buildPrincipal(user)
        val accessToken = jwtService.generateAccessToken(principal)
        val rawRefresh = issueRefreshToken(user.id, UUID.randomUUID(), userAgent, ipAddress, now)

        auditService.record(
            actorUserId = user.id,
            actorEmail = user.email,
            action = "LOGIN_SUCCESS",
            module = "IDENTITY",
            entityType = "USER",
            entityId = user.id.toString(),
            ipAddress = ipAddress,
            userAgent = userAgent
        )

        return toAuthResponse(accessToken, rawRefresh, principal)
    }

    @Transactional
    fun refresh(rawRefreshToken: String, ipAddress: String?, userAgent: String?): AuthTokensResponse {
        val now = Instant.now(clock)
        val hash = sha256(rawRefreshToken)
        val existing = refreshTokenRepository.findByTokenHash(hash)
            ?: throw UnauthorizedException("INVALID_REFRESH_TOKEN", "Invalid refresh token")

        if (existing.revokedAt != null) {
            // Reuse detected! Revoke entire token family immediately.
            refreshTokenRepository.revokeFamily(existing.familyId, now)
            auditService.record(
                actorUserId = existing.userId,
                actorEmail = null,
                action = "REFRESH_TOKEN_REUSE_DETECTED",
                module = "IDENTITY",
                entityType = "REFRESH_TOKEN_FAMILY",
                entityId = existing.familyId.toString(),
                ipAddress = ipAddress,
                userAgent = userAgent
            )
            throw UnauthorizedException("REFRESH_TOKEN_REUSED", "Session revoked due to token reuse")
        }

        if (existing.expiresAt.isBefore(now)) {
            existing.revokedAt = now
            refreshTokenRepository.save(existing)
            throw UnauthorizedException("REFRESH_TOKEN_EXPIRED", "Refresh token has expired")
        }

        val user = userRepository.findById(existing.userId)
            .orElseThrow { NotFoundException("USER_NOT_FOUND", "User not found") }

        if (!user.isActive || user.isLocked) {
            refreshTokenRepository.revokeFamily(existing.familyId, now)
            throw ForbiddenException("ACCOUNT_DISABLED", "User account is disabled or locked")
        }

        val newRawRefresh = generateRawToken()
        val newEntity = refreshTokenRepository.save(
            RefreshTokenEntity(
                userId = user.id,
                familyId = existing.familyId,
                tokenHash = sha256(newRawRefresh),
                expiresAt = now.plus(refreshTtlDays, ChronoUnit.DAYS),
                deviceInfo = userAgent?.take(255),
                ipAddress = ipAddress,
                createdAt = now
            )
        )

        existing.revokedAt = now
        existing.replacedByTokenId = newEntity.id
        refreshTokenRepository.save(existing)

        val principal = buildPrincipal(user)
        val accessToken = jwtService.generateAccessToken(principal)
        return toAuthResponse(accessToken, newRawRefresh, principal)
    }

    @Transactional
    fun logout(rawRefreshToken: String, actorUserId: UUID?, actorEmail: String?) {
        val hash = sha256(rawRefreshToken)
        val existing = refreshTokenRepository.findByTokenHash(hash) ?: return
        if (existing.revokedAt == null) {
            existing.revokedAt = Instant.now(clock)
            refreshTokenRepository.save(existing)
            auditService.record(
                actorUserId = actorUserId ?: existing.userId,
                actorEmail = actorEmail,
                action = "LOGOUT",
                module = "IDENTITY",
                entityType = "USER",
                entityId = existing.userId.toString()
            )
        }
    }

    @Transactional
    fun logoutAll(userId: UUID, actorEmail: String?) {
        val now = Instant.now(clock)
        refreshTokenRepository.revokeAllForUser(userId, now)
        auditService.record(
            actorUserId = userId,
            actorEmail = actorEmail,
            action = "LOGOUT_ALL_SESSIONS",
            module = "IDENTITY",
            entityType = "USER",
            entityId = userId.toString()
        )
    }

    @Transactional(readOnly = true)
    fun getCurrentUserSummary(userId: UUID): UserSummaryDto {
        val user = userRepository.findById(userId)
            .orElseThrow { NotFoundException("USER_NOT_FOUND", "User not found") }
        val principal = buildPrincipal(user)
        return UserSummaryDto(
            userId = principal.userId,
            email = principal.email,
            employeeId = principal.employeeId,
            roles = principal.roles,
            permissions = principal.permissions.mapValues { it.value.name }
        )
    }

    fun buildPrincipal(user: UserEntity): UserPrincipal {
        val userRoles = userRoleRepository.findByUserId(user.id)
        val roleIds = userRoles.map { it.role.id }
        val roleCodes = userRoles.map { it.role.code }.toSet()

        val permMap = mutableMapOf<String, DataScope>()
        if (roleIds.isNotEmpty()) {
            val rolePermissions = rolePermissionRepository.findByRoleIdIn(roleIds)
            for (rp in rolePermissions) {
                val code = rp.permission.code
                permMap[code] = rp.scope.maxOf(permMap[code])
            }
        }

        return UserPrincipal(
            userId = user.id,
            email = user.email,
            employeeId = user.employeeId,
            roles = roleCodes,
            permissions = permMap
        )
    }

    private fun issueRefreshToken(
        userId: UUID,
        familyId: UUID,
        deviceInfo: String?,
        ipAddress: String?,
        now: Instant
    ): String {
        val raw = generateRawToken()
        refreshTokenRepository.save(
            RefreshTokenEntity(
                userId = userId,
                familyId = familyId,
                tokenHash = sha256(raw),
                expiresAt = now.plus(refreshTtlDays, ChronoUnit.DAYS),
                deviceInfo = deviceInfo?.take(255),
                ipAddress = ipAddress,
                createdAt = now
            )
        )
        return raw
    }

    private fun generateRawToken(): String {
        val bytes = ByteArray(48)
        secureRandom.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    private fun sha256(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun toAuthResponse(accessToken: String, refreshToken: String, principal: UserPrincipal) =
        AuthTokensResponse(
            accessToken = accessToken,
            refreshToken = refreshToken,
            expiresInSeconds = accessTtlMinutes * 60,
            user = UserSummaryDto(
                userId = principal.userId,
                email = principal.email,
                employeeId = principal.employeeId,
                roles = principal.roles,
                permissions = principal.permissions.mapValues { it.value.name }
            )
        )
}

