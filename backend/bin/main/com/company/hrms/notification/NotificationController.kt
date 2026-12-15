package com.company.hrms.notification

import com.company.hrms.common.PageResponse
import com.company.hrms.identity.PermissionChecker
import org.springframework.data.domain.PageRequest
import org.springframework.web.bind.annotation.*
import java.util.UUID

data class UnreadCountResponse(val unreadCount: Long)

@RestController
@RequestMapping("/api/v1/notifications")
class NotificationController(
    private val notificationService: NotificationService,
    private val permissionChecker: PermissionChecker
) {
    @GetMapping
    fun listMine(
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int
    ): PageResponse<NotificationEntity> {
        val user = permissionChecker.currentPrincipal()
        return PageResponse.from(
            notificationService.listForUser(user.userId, PageRequest.of(page.coerceAtLeast(0), size.coerceIn(1, 100)))
        )
    }

    @GetMapping("/unread-count")
    fun unreadCount(): UnreadCountResponse {
        val user = permissionChecker.currentPrincipal()
        return UnreadCountResponse(notificationService.unreadCount(user.userId))
    }

    @PostMapping("/{id}/read")
    fun markRead(@PathVariable id: UUID): NotificationEntity {
        val user = permissionChecker.currentPrincipal()
        return notificationService.markRead(user.userId, id)
    }

    @PostMapping("/read-all")
    fun markAllRead(): Map<String, Int> {
        val user = permissionChecker.currentPrincipal()
        return mapOf("updated" to notificationService.markAllRead(user.userId))
    }
}

