package com.company.hrms.identity

import io.jsonwebtoken.Claims
import io.jsonwebtoken.Jwts
import io.jsonwebtoken.security.Keys
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Clock
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.UUID
import javax.crypto.SecretKey

@Service
class JwtService(
    @Value("\${hrms.security.jwt-secret}") rawSecret: String,
    @Value("\${hrms.security.access-token-ttl-minutes:15}") private val accessTokenTtlMinutes: Long,
    private val clock: Clock
) {
    private val signingKey: SecretKey

    init {
        val keyBytes = MessageDigest.getInstance("SHA-256")
            .digest(rawSecret.toByteArray(StandardCharsets.UTF_8))
        signingKey = Keys.hmacShaKeyFor(keyBytes)
    }

    fun generateAccessToken(principal: UserPrincipal): String {
        val now = Instant.now(clock)
        val exp = now.plus(accessTokenTtlMinutes, ChronoUnit.MINUTES)

        return Jwts.builder()
            .id(UUID.randomUUID().toString())
            .subject(principal.userId.toString())
            .issuedAt(Date.from(now))
            .expiration(Date.from(exp))
            .claim("email", principal.email)
            .claim("empId", principal.employeeId?.toString())
            .claim("roles", principal.roles.toList())
            .claim("perms", principal.permissions.mapValues { it.value.name })
            .signWith(signingKey)
            .compact()
    }

    fun parseAccessToken(token: String): UserPrincipal? {
        return try {
            val claims: Claims = Jwts.parser()
                .verifyWith(signingKey)
                .clock { Date.from(Instant.now(clock)) }
                .build()
                .parseSignedClaims(token)
                .payload

            val userId = UUID.fromString(claims.subject)
            val email = claims.get("email", String::class.java)
            val empIdStr = claims.get("empId", String::class.java)
            val empId = empIdStr?.let { UUID.fromString(it) }

            @Suppress("UNCHECKED_CAST")
            val roles = (claims.get("roles", List::class.java) as? List<String>)?.toSet() ?: emptySet()

            @Suppress("UNCHECKED_CAST")
            val permsRaw = claims.get("perms", Map::class.java) as? Map<String, String> ?: emptyMap()
            val perms = permsRaw.mapValues { DataScope.valueOf(it.value) }

            UserPrincipal(
                userId = userId,
                email = email,
                employeeId = empId,
                roles = roles,
                permissions = perms
            )
        } catch (_: Exception) {
            null
        }
    }
}

