package com.company.hrms.notification

import com.company.hrms.common.ForbiddenException
import com.company.hrms.common.NotFoundException
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant
import java.util.UUID

@Service
class NotificationService(
    private val notificationRepository: NotificationRepository,
    private val outboxEventRepository: OutboxEventRepository,
    private val clock: Clock
) {
    @Transactional
    fun enqueueInAppNotification(
        targetUserId: UUID,
        title: String,
        body: String,
        category: String,
        entityType: String? = null,
        entityId: String? = null
    ) {
        val now = Instant.now(clock)
        outboxEventRepository.save(
            OutboxEventEntity(
                aggregateType = entityType ?: "NOTIFICATION",
                aggregateId = entityId ?: targetUserId.toString(),
                eventType = "IN_APP_NOTIFICATION",
                payload = mapOf(
                    "userId" to targetUserId.toString(),
                    "title" to title,
                    "body" to body,
                    "category" to category,
                    "entityType" to entityType,
                    "entityId" to entityId
                ),
                createdAt = now,
                nextAttemptAt = now
            )
        )
    }

    @Transactional(readOnly = true)
    fun listForUser(userId: UUID, pageable: Pageable): Page<NotificationEntity> =
        notificationRepository.findByUserIdOrderByCreatedAtDesc(userId, pageable)

    @Transactional(readOnly = true)
    fun unreadCount(userId: UUID): Long =
        notificationRepository.countByUserIdAndIsReadFalse(userId)

    @Transactional
    fun markRead(userId: UUID, notificationId: UUID): NotificationEntity {
        val entity = notificationRepository.findById(notificationId)
            .orElseThrow { NotFoundException("NOTIFICATION_NOT_FOUND", "Notification not found") }
        if (entity.userId != userId) {
            throw ForbiddenException()
        }
        if (!entity.isRead) {
            entity.isRead = true
            entity.readAt = Instant.now(clock)
            notificationRepository.save(entity)
        }
        return entity
    }

    @Transactional
    fun markAllRead(userId: UUID): Int =
        notificationRepository.markAllRead(userId, Instant.now(clock))
}

