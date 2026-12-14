package com.company.hrms.audit

import jakarta.persistence.*
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.Instant
import java.util.UUID

@Entity
@Table(name = "audit_logs")
class AuditLogEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @Column(name = "event_id", nullable = false, unique = true)
    val eventId: UUID = UUID.randomUUID(),

    @Column(name = "occurred_at", nullable = false)
    val occurredAt: Instant,

    @Column(name = "actor_user_id")
    val actorUserId: UUID? = null,

    @Column(name = "actor_email")
    val actorEmail: String? = null,

    @Column(nullable = false)
    val action: String,

    @Column(nullable = false)
    val module: String,

    @Column(name = "entity_type", nullable = false)
    val entityType: String,

    @Column(name = "entity_id", nullable = false)
    val entityId: String,

    @Column(name = "ip_address")
    val ipAddress: String? = null,

    @Column(name = "user_agent")
    val userAgent: String? = null,

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", nullable = false)
    val metadata: Map<String, Any?> = emptyMap(),

    @Column(name = "prev_hash", nullable = false)
    val prevHash: String,

    @Column(name = "event_hash", nullable = false)
    val eventHash: String
)

