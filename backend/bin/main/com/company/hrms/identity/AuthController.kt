package com.company.hrms.identity

import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.Valid
import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.*

data class LoginRequest(
    @field:Email @field:NotBlank val email: String,
    @field:NotBlank val password: String
)

data class RefreshRequest(
    @field:NotBlank val refreshToken: String
)

data class LogoutRequest(
    @field:NotBlank val refreshToken: String
)

@RestController
@RequestMapping("/api/v1/auth")
class AuthController(
    private val authService: AuthService,
    private val permissionChecker: PermissionChecker
) {
    @PostMapping("/login")
    fun login(@Valid @RequestBody req: LoginRequest, request: HttpServletRequest): AuthTokensResponse {
        return authService.login(
            email = req.email,
            password = req.password,
            ipAddress = request.remoteAddr,
            userAgent = request.getHeader("User-Agent")
        )
    }

    @PostMapping("/refresh")
    fun refresh(@Valid @RequestBody req: RefreshRequest, request: HttpServletRequest): AuthTokensResponse {
        return authService.refresh(
            rawRefreshToken = req.refreshToken,
            ipAddress = request.remoteAddr,
            userAgent = request.getHeader("User-Agent")
        )
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun logout(@Valid @RequestBody req: LogoutRequest) {
        val principal = runCatching { permissionChecker.currentPrincipal() }.getOrNull()
        authService.logout(req.refreshToken, principal?.userId, principal?.email)
    }

    @PostMapping("/logout-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun logoutAll() {
        val principal = permissionChecker.currentPrincipal()
        authService.logoutAll(principal.userId, principal.email)
    }

    @GetMapping("/me")
    fun me(): UserSummaryDto {
        val principal = permissionChecker.currentPrincipal()
        return authService.getCurrentUserSummary(principal.userId)
    }
}

