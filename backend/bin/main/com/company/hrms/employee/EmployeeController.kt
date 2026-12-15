package com.company.hrms.employee

import com.company.hrms.common.PageResponse
import jakarta.validation.Valid
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.*
import java.util.UUID

@RestController
@RequestMapping("/api/v1/employees")
class EmployeeController(
    private val employeeService: EmployeeService
) {
    @GetMapping
    fun list(
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int
    ): PageResponse<EmployeeDto> {
        val pageable = PageRequest.of(page.coerceAtLeast(0), size.coerceIn(1, 100), Sort.by("createdAt").descending())
        return PageResponse.from(employeeService.listEmployees(pageable))
    }

    @GetMapping("/{id}")
    fun getOne(@PathVariable id: UUID): EmployeeDto = employeeService.getEmployee(id)

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun create(@Valid @RequestBody req: CreateEmployeeRequest): EmployeeDto = employeeService.createEmployee(req)

    @PutMapping("/{id}")
    fun update(@PathVariable id: UUID, @Valid @RequestBody req: UpdateEmployeeRequest): EmployeeDto =
        employeeService.updateEmployee(id, req)

    @PostMapping("/{id}/status")
    fun changeStatus(@PathVariable id: UUID, @Valid @RequestBody req: ChangeEmployeeStatusRequest): EmployeeDto =
        employeeService.changeStatus(id, req)

    @PutMapping("/{id}/sensitive")
    fun updateSensitive(@PathVariable id: UUID, @Valid @RequestBody req: UpdateSensitiveRequest): EmployeeDto =
        employeeService.updateSensitive(id, req)

    @GetMapping("/{id}/history")
    fun history(@PathVariable id: UUID): List<EmployeeHistoryEntity> = employeeService.getHistory(id)
}

