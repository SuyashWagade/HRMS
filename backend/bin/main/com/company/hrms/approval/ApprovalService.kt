package com.company.hrms.approval

import com.company.hrms.audit.AuditService
import com.company.hrms.common.*
import com.company.hrms.employee.EmployeeRepository
import com.company.hrms.identity.*
import com.company.hrms.notification.NotificationService
import com.company.hrms.organization.CompanyRepository
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant
import java.util.UUID

data class ApprovalDetailDto(
    val instance: ApprovalInstanceEntity,
    val actions: List<ApprovalActionEntity>
)

@Service
class ApprovalService(
    private val workflowRepository: ApprovalWorkflowRepository,
    private val stepRepository: ApprovalStepRepository,
    private val instanceRepository: ApprovalInstanceRepository,
    private val actionRepository: ApprovalActionRepository,
    private val employeeRepository: EmployeeRepository,
    private val userRepository: UserRepository,
    private val userRoleRepository: UserRoleRepository,
    private val companyRepository: CompanyRepository,
    private val notificationService: NotificationService,
    private val auditService: AuditService,
    private val clock: Clock
) {

    @Transactional
    fun submitRequest(
        requestType: RequestType,
        entityId: UUID,
        requesterEmployeeId: UUID,
        requesterUserId: UUID
    ): ApprovalInstanceEntity {
        val company = companyRepository.findAll().firstOrNull()
            ?: throw NotFoundException("COMPANY_NOT_FOUND", "Company not configured")
        val workflow = workflowRepository.findFirstByCompanyIdAndRequestTypeAndIsActiveTrueOrderByCreatedAtDesc(
            company.id, requestType
        ) ?: throw NotFoundException("WORKFLOW_NOT_FOUND", "No active approval workflow for $requestType")

        val steps = stepRepository.findByWorkflowIdOrderByStepOrderAsc(workflow.id)
        val snapshot = WorkflowSnapshot(
            workflowId = workflow.id.toString(),
            workflowName = workflow.name,
            autoApprove = workflow.autoApprove,
            steps = steps.map {
                SnapshotStep(
                    stepOrder = it.stepOrder,
                    approverType = it.approverType.name,
                    approverRoleCode = it.approverRoleCode,
                    approverUserId = it.approverUserId?.toString(),
                    slaHours = it.slaHours
                )
            }
        )

        val now = Instant.now(clock)
        if (workflow.autoApprove || snapshot.steps.isEmpty()) {
            val inst = instanceRepository.save(
                ApprovalInstanceEntity(
                    companyId = company.id,
                    workflowId = workflow.id,
                    requestType = requestType,
                    entityId = entityId,
                    requesterEmployeeId = requesterEmployeeId,
                    requesterUserId = requesterUserId,
                    status = ApprovalStatus.APPROVED,
                    currentStepOrder = 1,
                    workflowSnapshot = snapshot,
                    createdAt = now,
                    updatedAt = now
                )
            )
            actionRepository.save(
                ApprovalActionEntity(
                    instanceId = inst.id,
                    stepOrder = 1,
                    actorUserId = requesterUserId,
                    action = ApprovalActionType.AUTO_APPROVED,
                    comment = "Auto-approved by workflow policy",
                    actedAt = now
                )
            )
            notificationService.enqueueInAppNotification(
                targetUserId = requesterUserId,
                title = "${requestType.name} Auto-Approved",
                body = "Your ${requestType.name.lowercase().replace('_', ' ')} request was auto-approved.",
                category = "APPROVAL",
                entityType = requestType.name,
                entityId = entityId.toString()
            )
            return inst
        }

        val firstStep = snapshot.steps.first()
        val firstApproverId = resolveApproverUserId(firstStep, requesterEmployeeId, requesterUserId)

        val inst = instanceRepository.save(
            ApprovalInstanceEntity(
                companyId = company.id,
                workflowId = workflow.id,
                requestType = requestType,
                entityId = entityId,
                requesterEmployeeId = requesterEmployeeId,
                requesterUserId = requesterUserId,
                status = ApprovalStatus.PENDING,
                currentStepOrder = firstStep.stepOrder,
                currentApproverUserId = firstApproverId,
                workflowSnapshot = snapshot,
                createdAt = now,
                updatedAt = now
            )
        )

        actionRepository.save(
            ApprovalActionEntity(
                instanceId = inst.id,
                stepOrder = 0,
                actorUserId = requesterUserId,
                action = ApprovalActionType.SUBMITTED,
                actedAt = now
            )
        )

        notificationService.enqueueInAppNotification(
            targetUserId = firstApproverId,
            title = "Pending Approval: ${requestType.name}",
            body = "A new ${requestType.name.lowercase().replace('_', ' ')} request awaits your review.",
            category = "APPROVAL",
            entityType = requestType.name,
            entityId = entityId.toString()
        )

        return inst
    }

    @Transactional
    fun act(
        instanceId: UUID,
        actorPrincipal: UserPrincipal,
        action: ApprovalActionType,
        comment: String?,
        delegateToUserId: UUID? = null
    ): ApprovalInstanceEntity {
        val inst = instanceRepository.findById(instanceId)
            .orElseThrow { NotFoundException("APPROVAL_NOT_FOUND", "Approval instance not found") }

        if (inst.status != ApprovalStatus.PENDING) {
            throw ConflictException("APPROVAL_ALREADY_FINAL", "Approval is already ${inst.status}")
        }

        val now = Instant.now(clock)

        if (action == ApprovalActionType.CANCELLED) {
            if (actorPrincipal.userId != inst.requesterUserId) {
                throw ForbiddenException("ONLY_REQUESTER_CAN_CANCEL", "Only the requester can cancel this request")
            }
            inst.status = ApprovalStatus.CANCELLED
            inst.updatedAt = now
            instanceRepository.save(inst)
            actionRepository.save(
                ApprovalActionEntity(
                    instanceId = inst.id,
                    stepOrder = inst.currentStepOrder,
                    actorUserId = actorPrincipal.userId,
                    action = ApprovalActionType.CANCELLED,
                    comment = comment,
                    actedAt = now
                )
            )
            return inst
        }

        // Strict rule: Nobody can approve or reject their own request
        if (actorPrincipal.userId == inst.requesterUserId) {
            throw ForbiddenException("SELF_APPROVAL_FORBIDDEN", "Nobody can approve or reject their own request")
        }

        val isAssignedApprover = actorPrincipal.userId == inst.currentApproverUserId ||
            actorPrincipal.userId == inst.delegatedToUserId
        if (!isAssignedApprover) {
            throw ForbiddenException("NOT_ASSIGNED_APPROVER", "You are not the assigned approver for this step")
        }

        when (action) {
            ApprovalActionType.REJECTED -> {
                if (comment.isNullOrBlank()) {
                    throw UnprocessableException("REJECTION_COMMENT_REQUIRED", "Rejection requires a comment")
                }
                inst.status = ApprovalStatus.REJECTED
                inst.updatedAt = now
                instanceRepository.save(inst)
                actionRepository.save(
                    ApprovalActionEntity(
                        instanceId = inst.id,
                        stepOrder = inst.currentStepOrder,
                        actorUserId = actorPrincipal.userId,
                        action = ApprovalActionType.REJECTED,
                        comment = comment.trim(),
                        actedAt = now
                    )
                )
                notificationService.enqueueInAppNotification(
                    targetUserId = inst.requesterUserId,
                    title = "${inst.requestType.name} Rejected",
                    body = "Your request was rejected: ${comment.trim()}",
                    category = "APPROVAL",
                    entityType = inst.requestType.name,
                    entityId = inst.entityId.toString()
                )
            }

            ApprovalActionType.DELEGATED -> {
                val targetDelegate = delegateToUserId
                    ?: throw UnprocessableException("DELEGATE_REQUIRED", "delegateToUserId is required")
                if (targetDelegate == inst.requesterUserId) {
                    throw ForbiddenException("SELF_APPROVAL_FORBIDDEN", "Cannot delegate a request to its own requester")
                }
                inst.delegatedToUserId = targetDelegate
                inst.updatedAt = now
                instanceRepository.save(inst)
                actionRepository.save(
                    ApprovalActionEntity(
                        instanceId = inst.id,
                        stepOrder = inst.currentStepOrder,
                        actorUserId = actorPrincipal.userId,
                        action = ApprovalActionType.DELEGATED,
                        comment = comment?.trim(),
                        actedAt = now
                    )
                )
                notificationService.enqueueInAppNotification(
                    targetUserId = targetDelegate,
                    title = "Delegated Approval: ${inst.requestType.name}",
                    body = "An approval request has been delegated to you.",
                    category = "APPROVAL",
                    entityType = inst.requestType.name,
                    entityId = inst.entityId.toString()
                )
            }

            ApprovalActionType.APPROVED -> {
                actionRepository.save(
                    ApprovalActionEntity(
                        instanceId = inst.id,
                        stepOrder = inst.currentStepOrder,
                        actorUserId = actorPrincipal.userId,
                        action = ApprovalActionType.APPROVED,
                        comment = comment?.trim(),
                        actedAt = now
                    )
                )

                val nextStep = inst.workflowSnapshot.steps.firstOrNull { it.stepOrder > inst.currentStepOrder }
                if (nextStep == null) {
                    inst.status = ApprovalStatus.APPROVED
                    inst.delegatedToUserId = null
                    inst.updatedAt = now
                    instanceRepository.save(inst)

                    notificationService.enqueueInAppNotification(
                        targetUserId = inst.requesterUserId,
                        title = "${inst.requestType.name} Approved",
                        body = "Your ${inst.requestType.name.lowercase().replace('_', ' ')} request has been approved.",
                        category = "APPROVAL",
                        entityType = inst.requestType.name,
                        entityId = inst.entityId.toString()
                    )
                } else {
                    val nextApprover = resolveApproverUserId(nextStep, inst.requesterEmployeeId, inst.requesterUserId)
                    inst.currentStepOrder = nextStep.stepOrder
                    inst.currentApproverUserId = nextApprover
                    inst.delegatedToUserId = null
                    inst.updatedAt = now
                    instanceRepository.save(inst)

                    notificationService.enqueueInAppNotification(
                        targetUserId = nextApprover,
                        title = "Pending Approval (Step ${nextStep.stepOrder}): ${inst.requestType.name}",
                        body = "A request awaits your step-${nextStep.stepOrder} approval.",
                        category = "APPROVAL",
                        entityType = inst.requestType.name,
                        entityId = inst.entityId.toString()
                    )
                }
            }

            else -> throw UnprocessableException("INVALID_ACTION", "Unsupported approval action: $action")
        }

        auditService.record(
            actorUserId = actorPrincipal.userId,
            actorEmail = actorPrincipal.email,
            action = "APPROVAL_${action.name}",
            module = "APPROVAL",
            entityType = inst.requestType.name,
            entityId = inst.entityId.toString(),
            metadata = mapOf("instanceId" to inst.id.toString(), "step" to inst.currentStepOrder)
        )

        return inst
    }

    @Transactional(readOnly = true)
    fun listPendingForUser(userId: UUID, pageable: Pageable): Page<ApprovalInstanceEntity> =
        instanceRepository.findPendingForApprover(userId, pageable)

    @Transactional(readOnly = true)
    fun listSubmittedByUser(userId: UUID, pageable: Pageable): Page<ApprovalInstanceEntity> =
        instanceRepository.findByRequesterUserIdOrderByCreatedAtDesc(userId, pageable)

    @Transactional(readOnly = true)
    fun getDetail(instanceId: UUID, actor: UserPrincipal): ApprovalDetailDto {
        val inst = instanceRepository.findById(instanceId)
            .orElseThrow { NotFoundException("APPROVAL_NOT_FOUND", "Approval instance not found") }
        val isParticipant = actor.userId == inst.requesterUserId ||
            actor.userId == inst.currentApproverUserId ||
            actor.userId == inst.delegatedToUserId ||
            actor.roles.any { it == "HR_ADMIN" || it == "SUPER_ADMIN" }
        if (!isParticipant) {
            throw ForbiddenException()
        }
        return ApprovalDetailDto(inst, actionRepository.findByInstanceIdOrderByActedAtAsc(inst.id))
    }

    private fun resolveApproverUserId(
        step: SnapshotStep,
        requesterEmployeeId: UUID,
        requesterUserId: UUID
    ): UUID {
        return when (ApproverType.valueOf(step.approverType)) {
            ApproverType.DIRECT_MANAGER -> {
                val emp = employeeRepository.findById(requesterEmployeeId)
                    .orElseThrow { NotFoundException("EMPLOYEE_NOT_FOUND", "Requester employee not found") }
                val managerEmpId = emp.reportingManagerId
                if (managerEmpId != null) {
                    userRepository.findByEmployeeId(managerEmpId)?.id
                        ?: findFallbackHrUser(requesterUserId)
                } else {
                    findFallbackHrUser(requesterUserId)
                }
            }
            ApproverType.HR_ADMIN -> findFallbackHrUser(requesterUserId)
            ApproverType.ROLE -> {
                val roleCode = step.approverRoleCode ?: "HR_ADMIN"
                userRoleRepository.findByRoleCode(roleCode)
                    .map { it.user.id }
                    .firstOrNull { it != requesterUserId }
                    ?: findFallbackHrUser(requesterUserId)
            }
            ApproverType.SPECIFIC_USER -> {
                step.approverUserId?.let { UUID.fromString(it) }
                    ?: findFallbackHrUser(requesterUserId)
            }
        }
    }

    private fun findFallbackHrUser(excludeUserId: UUID): UUID {
        return userRoleRepository.findByRoleCode("HR_ADMIN")
            .map { it.user.id }
            .firstOrNull { it != excludeUserId }
            ?: throw UnprocessableException("NO_APPROVER_AVAILABLE", "No eligible approver found")
    }
}

