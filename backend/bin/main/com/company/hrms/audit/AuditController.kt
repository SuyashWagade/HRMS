package com.company.hrms.audit

import com.company.hrms.common.PageResponse
import com.company.hrms.identity.PermissionChecker
import org.springframework.data.domain.PageRequest
import org.springframework.web.bind.annotation.*
import java.time.Instant
import java.util.UUID

data class AuditLogDto(
    val id: Long,
    val eventId: UUID,
    val occurredAt: Instant,
    val actorUserId: UUID?,
    val actorEmail: String?,
    val action: String,
    val module: String,
    val entityType: String,
    val entityId: String,
    val ipAddress: String?,
    val metadata: Map<String, Any?>
)

data class ChainVerificationResponse(val valid: Boolean)

@RestController
@RequestMapping("/api/v1/audit-logs")
class AuditController(
    private val auditService: AuditService,
    private val permissionChecker: PermissionChecker
) {
    @GetMapping
    fun listAuditLogs(
        @RequestParam(required = false) module: String?,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "25") size: Int
    ): PageResponse<AuditLogDto> {
        permissionChecker.requirePermission("AUDIT_LOG_READ")
        val clampedSize = size.coerceIn(1, 100)
        val result = auditService.search(module, PageRequest.of(page.coerceAtLeast(0), clampedSize))
        return PageResponse.from(
            result.map {
                AuditLogDto(
                    id = it.id!!,
                    eventId = it.eventId,
                    occurredAt = it.occurredAt,
                    actorUserId = it.actorUserId,
                    actorEmail = it.actorEmail,
                    action = it.action,
                    module = it.module,
                    entityType = it.entityType,
                    entityId = it.entityId,
                    ipAddress = it.ipAddress,
                    metadata = it.metadata
                )
            }
        )
    }

    @GetMapping("/verify-chain")
    fun verifyChain(): ChainVerificationResponse {
        permissionChecker.requirePermission("AUDIT_LOG_READ")
        return ChainVerificationResponse(valid = auditService.verifyChain())
    }
}

