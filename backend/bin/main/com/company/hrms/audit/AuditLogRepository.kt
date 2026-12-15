package com.company.hrms.audit

import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

interface AuditLogRepository : JpaRepository<AuditLogEntity, Long> {
    fun findTopByOrderByIdDesc(): AuditLogEntity?
    fun findAllByOrderByIdDesc(pageable: Pageable): Page<AuditLogEntity>
    fun findByModuleOrderByIdDesc(module: String, pageable: Pageable): Page<AuditLogEntity>
    fun findByActorUserIdOrderByIdDesc(actorUserId: UUID, pageable: Pageable): Page<AuditLogEntity>
}

