package com.company.hrms.common

import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ProblemDetail
import org.springframework.security.access.AccessDeniedException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import java.net.URI
import java.util.UUID

@RestControllerAdvice
class GlobalExceptionHandler {
    private val log = LoggerFactory.getLogger(javaClass)

    @ExceptionHandler(ApiException::class)
    fun handleApiException(ex: ApiException): ProblemDetail {
        val pd = ProblemDetail.forStatusAndDetail(ex.status, ex.message)
        pd.type = URI.create("https://hrms.internal/errors/${ex.code.lowercase().replace('_', '-')}")
        pd.title = ex.status.reasonPhrase
        pd.setProperty("code", ex.code)
        pd.setProperty("traceId", UUID.randomUUID().toString().take(12))
        return pd
    }

    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun handleValidation(ex: MethodArgumentNotValidException): ProblemDetail {
        val pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Validation failed")
        pd.type = URI.create("https://hrms.internal/errors/validation-error")
        pd.title = "Validation Error"
        pd.setProperty("code", "VALIDATION_ERROR")
        pd.setProperty(
            "errors",
            ex.bindingResult.fieldErrors.associate { it.field to (it.defaultMessage ?: "Invalid value") }
        )
        return pd
    }

    @ExceptionHandler(AccessDeniedException::class)
    fun handleAccessDenied(ex: AccessDeniedException): ProblemDetail {
        val pd = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, "Access denied")
        pd.type = URI.create("https://hrms.internal/errors/access-denied")
        pd.title = "Forbidden"
        pd.setProperty("code", "ACCESS_DENIED")
        return pd
    }

    @ExceptionHandler(Exception::class)
    fun handleUnexpected(ex: Exception): ProblemDetail {
        val traceId = UUID.randomUUID().toString().take(12)
        log.error("Unhandled exception [traceId={}]: {}", traceId, ex.message, ex)
        val pd = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred")
        pd.type = URI.create("https://hrms.internal/errors/internal-error")
        pd.title = "Internal Server Error"
        pd.setProperty("code", "INTERNAL_ERROR")
        pd.setProperty("traceId", traceId)
        return pd
    }
}

