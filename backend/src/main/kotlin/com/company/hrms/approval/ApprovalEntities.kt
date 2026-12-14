package com.company.hrms.approval

import jakarta.persistence.*
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.Instant
import java.util.UUID

enum class RequestType {
    LEAVE_REQUEST, REGULARIZATION, OUTSIDE_MOVEMENT, OVERTIME, SHIFT_CHANGE, DOCUMENT_REQUEST
}

enum class ApprovalStatus {
    PENDING, APPROVED, REJECTED, CANCELLED
}

enum class ApproverType {
    DIRECT_MANAGER, ROLE, SPECIFIC_USER, HR_ADMIN
}

enum class ApprovalActionType {
    SUBMITTED, APPROVED, REJECTED, DELEGATED, CANCELLED, AUTO_APPROVED
}

data class SnapshotStep(
    val stepOrder: Int,
    val approverType: String,
    val approverRoleCode: String?,
    val approverUserId: String?,
    val slaHours: Int
)

data class WorkflowSnapshot(
    val workflowId: String,
    val workflowName: String,
    val autoApprove: Boolean,
    val steps: List<SnapshotStep>
)

@Entity
@Table(name = "approval_workflows")
class ApprovalWorkflowEntity(
    @Id
    val id: UUID = UUID.randomUUID(),

    @Column(name = "company_id", nullable = false)
    val companyId: UUID,

    @Enumerated(EnumType.STRING)
    @Column(name = "request_type", nullable = false)
    val requestType: RequestType,

    @Column(nullable = false)
    var name: String,

    @Column(name = "is_active", nullable = false)
    var isActive: Boolean = true,

    @Column(name = "auto_approve", nullable = false)
    var autoApprove: Boolean = false,

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "condition_json", columnDefinition = "jsonb", nullable = false)
    var conditionJson: Map<String, Any?> = emptyMap(),

    @Column(name = "created_at", nullable = false)
    val createdAt: Instant = Instant.now(),

    @Column(name = "updated_at", nullable = false)
    var updatedAt: Instant = Instant.now()
)

@Entity
@Table(name = "approval_steps")
class ApprovalStepEntity(
    @Id
    val id: UUID = UUID.randomUUID(),

    @Column(name = "workflow_id", nullable = false)
    val workflowId: UUID,

    @Column(name = "step_order", nullable = false)
    val stepOrder: Int,

    @Enumerated(EnumType.STRING)
    @Column(name = "approver_type", nullable = false)
    val approverType: ApproverType,

    @Column(name = "approver_role_code")
    val approverRoleCode: String? = null,

    @Column(name = "approver_user_id")
    val approverUserId: UUID? = null,

    @Column(name = "sla_hours", nullable = false)
    val slaHours: Int = 48
)

@Entity
@Table(name = "approval_instances")
class ApprovalInstanceEntity(
    @Id
    val id: UUID = UUID.randomUUID(),

    @Column(name = "company_id", nullable = false)
    val companyId: UUID,

    @Column(name = "workflow_id")
    val workflowId: UUID?,

    @Enumerated(EnumType.STRING)
    @Column(name = "request_type", nullable = false)
    val requestType: RequestType,

    @Column(name = "entity_id", nullable = false)
    val entityId: UUID,

    @Column(name = "requester_employee_id", nullable = false)
    val requesterEmployeeId: UUID,

    @Column(name = "requester_user_id", nullable = false)
    val requesterUserId: UUID,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    var status: ApprovalStatus = ApprovalStatus.PENDING,

    @Column(name = "current_step_order", nullable = false)
    var currentStepOrder: Int = 1,

    @Column(name = "current_approver_user_id")
    var currentApproverUserId: UUID? = null,

    @Column(name = "delegated_to_user_id")
    var delegatedToUserId: UUID? = null,

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "workflow_snapshot", columnDefinition = "jsonb", nullable = false)
    val workflowSnapshot: WorkflowSnapshot,

    @Column(name = "reminder_sent_at")
    var reminderSentAt: Instant? = null,

    @Column(name = "created_at", nullable = false)
    val createdAt: Instant = Instant.now(),

    @Column(name = "updated_at", nullable = false)
    var updatedAt: Instant = Instant.now()
)

@Entity
@Table(name = "approval_actions")
class ApprovalActionEntity(
    @Id
    val id: UUID = UUID.randomUUID(),

    @Column(name = "instance_id", nullable = false)
    val instanceId: UUID,

    @Column(name = "step_order", nullable = false)
    val stepOrder: Int,

    @Column(name = "actor_user_id", nullable = false)
    val actorUserId: UUID,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    val action: ApprovalActionType,

    val comment: String? = null,

    @Column(name = "acted_at", nullable = false)
    val actedAt: Instant = Instant.now()
)

