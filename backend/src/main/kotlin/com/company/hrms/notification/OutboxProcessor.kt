package com.company.hrms.notification

import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

@Component
class OutboxProcessor(
    private val outboxEventRepository: OutboxEventRepository,
    private val notificationRepository: NotificationRepository,
    private val clock: Clock
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Scheduled(fixedDelay = 5000)
    @Transactional
    fun processPendingEvents() {
        val now = Instant.now(clock)
        val pending = outboxEventRepository.findTop50ByStatusAndNextAttemptAtLessThanEqualOrderByCreatedAtAsc("PENDING", now)
        for (event in pending) {
            try {
                if (event.eventType == "IN_APP_NOTIFICATION") {
                    val userId = UUID.fromString(event.payload["userId"] as String)
                    notificationRepository.save(
                        NotificationEntity(
                            userId = userId,
                            title = event.payload["title"] as String,
                            body = event.payload["body"] as String,
                            category = event.payload["category"] as String,
                            entityType = event.payload["entityType"] as? String,
                            entityId = event.payload["entityId"] as? String,
                            createdAt = now
                        )
                    )
                }
                event.status = "PROCESSED"
                event.processedAt = now
            } catch (ex: Exception) {
                log.warn("Outbox event {} failed: {}", event.id, ex.message)
                event.retryCount += 1
                if (event.retryCount >= 5) {
                    event.status = "FAILED"
                } else {
                    event.nextAttemptAt = now.plus((event.retryCount * 10).toLong(), ChronoUnit.SECONDS)
                }
            }
            outboxEventRepository.save(event)
        }
    }
}

