package com.company.hrms.approval

import com.company.hrms.common.NotFoundException
import com.company.hrms.common.PageResponse
import com.company.hrms.identity.PermissionChecker
import com.company.hrms.organization.CompanyRepository
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import org.springframework.data.domain.PageRequest
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.*
import java.time.Clock
import java.time.Instant
import java.util.UUID

data class ApprovalActRequest(
    @field:NotNull val action: ApprovalActionType,
    val comment: String? = null,
    val delegateToUserId: UUID? = null
)

data class WorkflowStepInput(
    val stepOrder: Int,
    val approverType: ApproverType,
    val approverRoleCode: String? = null,
    val approverUserId: UUID? = null,
    val slaHours: Int = 48
)

data class CreateWorkflowRequest(
    @field:NotNull val requestType: RequestType,
    @field:NotBlank val name: String,
    val autoApprove: Boolean = false,
    val steps: List<WorkflowStepInput> = emptyList()
)

data class WorkflowWithStepsDto(
    val workflow: ApprovalWorkflowEntity,
    val steps: List<ApprovalStepEntity>
)

@RestController
@RequestMapping("/api/v1/approvals")
class ApprovalController(
    private val approvalService: ApprovalService,
    private val workflowRepository: ApprovalWorkflowRepository,
    private val stepRepository: ApprovalStepRepository,
    private val companyRepository: CompanyRepository,
    private val permissionChecker: PermissionChecker,
    private val clock: Clock
) {
    @GetMapping("/pending")
    fun listPending(
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int
    ): PageResponse<ApprovalInstanceEntity> {
        permissionChecker.requirePermission("APPROVAL_ACT")
        val actor = permissionChecker.currentPrincipal()
        return PageResponse.from(
            approvalService.listPendingForUser(actor.userId, PageRequest.of(page.coerceAtLeast(0), size.coerceIn(1, 100)))
        )
    }

    @GetMapping("/mine")
    fun listMine(
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int
    ): PageResponse<ApprovalInstanceEntity> {
        permissionChecker.requirePermission("APPROVAL_READ")
        val actor = permissionChecker.currentPrincipal()
        return PageResponse.from(
            approvalService.listSubmittedByUser(actor.userId, PageRequest.of(page.coerceAtLeast(0), size.coerceIn(1, 100)))
        )
    }

    @GetMapping("/{id}")
    fun getDetail(@PathVariable id: UUID): ApprovalDetailDto {
        permissionChecker.requirePermission("APPROVAL_READ")
        val actor = permissionChecker.currentPrincipal()
        return approvalService.getDetail(id, actor)
    }

    @PostMapping("/{id}/act")
    fun act(@PathVariable id: UUID, @Valid @RequestBody req: ApprovalActRequest): ApprovalInstanceEntity {
        if (req.action != ApprovalActionType.CANCELLED) {
            permissionChecker.requirePermission("APPROVAL_ACT")
        } else {
            permissionChecker.requirePermission("APPROVAL_READ")
        }
        val actor = permissionChecker.currentPrincipal()
        return approvalService.act(id, actor, req.action, req.comment, req.delegateToUserId)
    }

    @GetMapping("/workflows")
    @Transactional(readOnly = true)
    fun listWorkflows(): List<WorkflowWithStepsDto> {
        permissionChecker.requirePermission("APPROVAL_WORKFLOW_WRITE")
        val company = companyRepository.findAll().firstOrNull()
            ?: throw NotFoundException("COMPANY_NOT_FOUND", "Company not configured")
        return workflowRepository.findByCompanyIdOrderByRequestTypeAscNameAsc(company.id).map { wf ->
            WorkflowWithStepsDto(wf, stepRepository.findByWorkflowIdOrderByStepOrderAsc(wf.id))
        }
    }

    @PostMapping("/workflows")
    @Transactional
    fun createWorkflow(@Valid @RequestBody req: CreateWorkflowRequest): WorkflowWithStepsDto {
        permissionChecker.requirePermission("APPROVAL_WORKFLOW_WRITE")
        val company = companyRepository.findAll().firstOrNull()
            ?: throw NotFoundException("COMPANY_NOT_FOUND", "Company not configured")
        val now = Instant.now(clock)

        // Deactivate previous active workflow for this requestType
        workflowRepository.findFirstByCompanyIdAndRequestTypeAndIsActiveTrueOrderByCreatedAtDesc(
            company.id, req.requestType
        )?.let { prev ->
            prev.isActive = false
            prev.updatedAt = now
            workflowRepository.save(prev)
        }

        val wf = workflowRepository.save(
            ApprovalWorkflowEntity(
                companyId = company.id,
                requestType = req.requestType,
                name = req.name.trim(),
                isActive = true,
                autoApprove = req.autoApprove,
                createdAt = now,
                updatedAt = now
            )
        )
        val savedSteps = req.steps.sortedBy { it.stepOrder }.map { s ->
            stepRepository.save(
                ApprovalStepEntity(
                    workflowId = wf.id,
                    stepOrder = s.stepOrder,
                    approverType = s.approverType,
                    approverRoleCode = s.approverRoleCode,
                    approverUserId = s.approverUserId,
                    slaHours = s.slaHours
                )
            )
        }
        return WorkflowWithStepsDto(wf, savedSteps)
    }
}

