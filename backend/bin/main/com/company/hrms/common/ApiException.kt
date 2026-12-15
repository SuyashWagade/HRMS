package com.company.hrms.common

import org.springframework.http.HttpStatus

open class ApiException(
    val status: HttpStatus,
    val code: String,
    override val message: String
) : RuntimeException(message)

class NotFoundException(code: String, message: String) :
    ApiException(HttpStatus.NOT_FOUND, code, message)

class ForbiddenException(code: String = "ACCESS_DENIED", message: String = "You do not have permission to perform this action") :
    ApiException(HttpStatus.FORBIDDEN, code, message)

class UnauthorizedException(code: String = "UNAUTHORIZED", message: String = "Authentication required") :
    ApiException(HttpStatus.UNAUTHORIZED, code, message)

class ConflictException(code: String, message: String) :
    ApiException(HttpStatus.CONFLICT, code, message)

class UnprocessableException(code: String, message: String) :
    ApiException(HttpStatus.UNPROCESSABLE_ENTITY, code, message)

