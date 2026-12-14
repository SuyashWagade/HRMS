package com.company.hrms.identity

import com.company.hrms.common.ForbiddenException
import com.company.hrms.common.UnauthorizedException
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.stereotype.Component

@Component
class PermissionChecker {

    fun currentPrincipal(): UserPrincipal {
        val auth = SecurityContextHolder.getContext().authentication
            ?: throw UnauthorizedException()
        return auth.principal as? UserPrincipal
            ?: throw UnauthorizedException()
    }

    fun requirePermission(permissionCode: String): DataScope {
        val principal = currentPrincipal()
        return principal.permissions[permissionCode]
            ?: throw ForbiddenException(
                code = "MISSING_PERMISSION",
                message = "Missing required permission: $permissionCode"
            )
    }

    fun hasPermission(permissionCode: String): Boolean {
        val auth = SecurityContextHolder.getContext().authentication ?: return false
        val principal = auth.principal as? UserPrincipal ?: return false
        return principal.permissions.containsKey(permissionCode)
    }
}

