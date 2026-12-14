package com.company.hrms.notification

import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import java.time.Instant
import java.util.UUID

interface NotificationRepository : JpaRepository<NotificationEntity, UUID> {
    fun findByUserIdOrderByCreatedAtDesc(userId: UUID, pageable: Pageable): Page<NotificationEntity>
    fun countByUserIdAndIsReadFalse(userId: UUID): Long

    @Modifying
    @Query("UPDATE NotificationEntity n SET n.isRead = true, n.readAt = :now WHERE n.userId = :userId AND n.isRead = false")
    fun markAllRead(userId: UUID, now: Instant): Int
}

interface OutboxEventRepository : JpaRepository<OutboxEventEntity, UUID> {
    fun findTop50ByStatusAndNextAttemptAtLessThanEqualOrderByCreatedAtAsc(
        status: String,
        now: Instant
    ): List<OutboxEventEntity>
}

