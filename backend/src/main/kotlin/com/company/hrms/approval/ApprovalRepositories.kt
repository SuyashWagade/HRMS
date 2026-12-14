package com.company.hrms.approval

import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import java.util.UUID

interface ApprovalWorkflowRepository : JpaRepository<ApprovalWorkflowEntity, UUID> {
    fun findFirstByCompanyIdAndRequestTypeAndIsActiveTrueOrderByCreatedAtDesc(
        companyId: UUID,
        requestType: RequestType
    ): ApprovalWorkflowEntity?

    fun findByCompanyIdOrderByRequestTypeAscNameAsc(companyId: UUID): List<ApprovalWorkflowEntity>
}

interface ApprovalStepRepository : JpaRepository<ApprovalStepEntity, UUID> {
    fun findByWorkflowIdOrderByStepOrderAsc(workflowId: UUID): List<ApprovalStepEntity>
    fun deleteByWorkflowId(workflowId: UUID)
}

interface ApprovalInstanceRepository : JpaRepository<ApprovalInstanceEntity, UUID> {
    fun findByRequestTypeAndEntityId(requestType: RequestType, entityId: UUID): ApprovalInstanceEntity?

    @Query(
        """
        SELECT a FROM ApprovalInstanceEntity a
        WHERE a.status = 'PENDING'
          AND (a.currentApproverUserId = :userId OR a.delegatedToUserId = :userId)
        ORDER BY a.createdAt ASC
        """
    )
    fun findPendingForApprover(userId: UUID, pageable: Pageable): Page<ApprovalInstanceEntity>

    fun findByRequesterUserIdOrderByCreatedAtDesc(requesterUserId: UUID, pageable: Pageable): Page<ApprovalInstanceEntity>
}

interface ApprovalActionRepository : JpaRepository<ApprovalActionEntity, UUID> {
    fun findByInstanceIdOrderByActedAtAsc(instanceId: UUID): List<ApprovalActionEntity>
}

