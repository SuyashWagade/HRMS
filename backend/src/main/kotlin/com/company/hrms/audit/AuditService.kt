package com.company.hrms.audit

import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Clock
import java.time.Instant
import java.util.UUID

@Service
class AuditService(
    private val auditLogRepository: AuditLogRepository,
    private val objectMapper: ObjectMapper,
    private val clock: Clock
) {
    companion object {
        private val SENSITIVE_KEYS = setOf(
            "password", "passwordhash", "token", "refreshtoken", "secret",
            "bankaccountnumber", "pan", "uan", "esic", "salary", "ctc"
        )
        private const val GENESIS_HASH = "0000000000000000000000000000000000000000000000000000000000000000"
    }

    @Transactional
    fun record(
        actorUserId: UUID?,
        actorEmail: String?,
        action: String,
        module: String,
        entityType: String,
        entityId: String,
        ipAddress: String? = null,
        userAgent: String? = null,
        metadata: Map<String, Any?> = emptyMap()
    ): AuditLogEntity {
        val sanitized = sanitizeMetadata(metadata)
        val occurredAt = Instant.now(clock)
        val prevHash = auditLogRepository.findTopByOrderByIdDesc()?.eventHash ?: GENESIS_HASH
        val eventHash = computeHash(
            prevHash = prevHash,
            occurredAt = occurredAt,
            actorUserId = actorUserId,
            action = action,
            module = module,
            entityType = entityType,
            entityId = entityId,
            metadataJson = objectMapper.writeValueAsString(sanitized)
        )

        return auditLogRepository.save(
            AuditLogEntity(
                occurredAt = occurredAt,
                actorUserId = actorUserId,
                actorEmail = actorEmail,
                action = action,
                module = module,
                entityType = entityType,
                entityId = entityId,
                ipAddress = ipAddress,
                userAgent = userAgent?.take(512),
                metadata = sanitized,
                prevHash = prevHash,
                eventHash = eventHash
            )
        )
    }

    @Transactional(readOnly = true)
    fun search(module: String?, pageable: Pageable): Page<AuditLogEntity> {
        return if (!module.isNullOrBlank()) {
            auditLogRepository.findByModuleOrderByIdDesc(module.uppercase(), pageable)
        } else {
            auditLogRepository.findAllByOrderByIdDesc(pageable)
        }
    }

    @Transactional(readOnly = true)
    fun verifyChain(): Boolean {
        val all = auditLogRepository.findAll().sortedBy { it.id ?: 0L }
        var expectedPrev = GENESIS_HASH
        for (entry in all) {
            if (entry.prevHash != expectedPrev) return false
            val recalculated = computeHash(
                prevHash = entry.prevHash,
                occurredAt = entry.occurredAt,
                actorUserId = entry.actorUserId,
                action = entry.action,
                module = entry.module,
                entityType = entry.entityType,
                entityId = entry.entityId,
                metadataJson = objectMapper.writeValueAsString(entry.metadata)
            )
            if (entry.eventHash != recalculated) return false
            expectedPrev = entry.eventHash
        }
        return true
    }

    private fun sanitizeMetadata(raw: Map<String, Any?>): Map<String, Any?> {
        return raw.mapValues { (key, value) ->
            if (SENSITIVE_KEYS.contains(key.lowercase().replace("_", ""))) "[REDACTED]" else value
        }
    }

    private fun computeHash(
        prevHash: String,
        occurredAt: Instant,
        actorUserId: UUID?,
        action: String,
        module: String,
        entityType: String,
        entityId: String,
        metadataJson: String
    ): String {
        val payload = listOf(
            prevHash,
            occurredAt.toString(),
            actorUserId?.toString() ?: "SYSTEM",
            action,
            module,
            entityType,
            entityId,
            metadataJson
        ).joinToString("|")

        val digest = MessageDigest.getInstance("SHA-256")
            .digest(payload.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}

