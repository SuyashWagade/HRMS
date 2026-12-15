package com.company.hrms.common

import org.springframework.data.domain.Page

data class PageResponse<T>(
    val items: List<T>,
    val page: Int,
    val size: Int,
    val totalItems: Long,
    val totalPages: Int
) {
    companion object {
        fun <T> from(springPage: Page<T>): PageResponse<T> = PageResponse(
            items = springPage.content,
            page = springPage.number,
            size = springPage.size,
            totalItems = springPage.totalElements,
            totalPages = springPage.totalPages
        )
    }
}

