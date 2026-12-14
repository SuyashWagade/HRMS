package com.company.hrms

import com.company.hrms.audit.AuditService
import com.company.hrms.identity.*
import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.http.MediaType
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import java.util.UUID

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class Phase2SecurityAndEmployeeIntegrationTest {

    companion object {
        @Container
        @ServiceConnection
        val postgres = PostgreSQLContainer("postgres:16-alpine")
    }

    @Autowired lateinit var mockMvc: MockMvc
    @Autowired lateinit var objectMapper: ObjectMapper
    @Autowired lateinit var userRepository: UserRepository
    @Autowired lateinit var roleRepository: RoleRepository
    @Autowired lateinit var userRoleRepository: UserRoleRepository
    @Autowired lateinit var passwordEncoder: PasswordEncoder
    @Autowired lateinit var auditService: AuditService

    private val branchId = UUID.fromString("00000000-0000-0000-0000-000000000010")
    private val engDeptId = UUID.fromString("00000000-0000-0000-0000-000000000101")
    private val hrDeptId = UUID.fromString("00000000-0000-0000-0000-000000000102")
    private val sweDesigId = UUID.fromString("00000000-0000-0000-0000-000000000201")

    @BeforeEach
    fun ensureTestUsers() {
        createUserIfMissing("superadmin@test.local", "SuperPass#123", "SUPER_ADMIN")
        createUserIfMissing("hradmin@test.local", "HrPass#123", "HR_ADMIN")
    }

    private fun createUserIfMissing(email: String, rawPass: String, roleCode: String) {
        if (userRepository.existsByEmailIgnoreCase(email)) return
        val role = roleRepository.findByCode(roleCode)!!
        val user = userRepository.save(
            UserEntity(email = email, passwordHash = passwordEncoder.encode(rawPass))
        )
        userRoleRepository.save(UserRoleEntity(user = user, role = role))
    }

    private fun login(email: String, password: String): Pair<String, String> {
        val body = objectMapper.writeValueAsString(mapOf("email" to email, "password" to password))
        val res = mockMvc.perform(
            post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
        )
            .andExpect(status().isOk)
            .andReturn()
            .response
            .contentAsString
        val tree = objectMapper.readTree(res)
        return tree["accessToken"].asText() to tree["refreshToken"].asText()
    }

    @Test
    fun `refresh token rotation works and reuse revokes entire family`() {
        val (_, refresh1) = login("superadmin@test.local", "SuperPass#123")

        val rotRes = mockMvc.perform(
            post("/api/v1/auth/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("refreshToken" to refresh1)))
        )
            .andExpect(status().isOk)
            .andReturn()
            .response
            .contentAsString
        val refresh2 = objectMapper.readTree(rotRes)["refreshToken"].asText()

        // Reusing refresh1 must fail with 401 and revoke refresh2's family
        mockMvc.perform(
            post("/api/v1/auth/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("refreshToken" to refresh1)))
        ).andExpect(status().isUnauthorized)

        // refresh2 must now also be rejected because the family was revoked
        mockMvc.perform(
            post("/api/v1/auth/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("refreshToken" to refresh2)))
        ).andExpect(status().isUnauthorized)
    }

    @Test
    fun `RBAC scope enforcement blocks unauthorized employee and sensitive access`() {
        val (hrToken, _) = login("hradmin@test.local", "HrPass#123")
        val (superToken, _) = login("superadmin@test.local", "SuperPass#123")

        // HR Admin creates an Engineering employee with login account
        val empPayload = mapOf(
            "firstName" to "Aarav",
            "lastName" to "Sharma",
            "workEmail" to "aarav.sharma@test.local",
            "phoneNumber" to "9876543210",
            "branchId" to branchId,
            "departmentId" to engDeptId,
            "designationId" to sweDesigId,
            "employmentType" to "FULL_TIME",
            "status" to "PROBATION",
            "dateOfJoining" to "2026-04-01",
            "initialPassword" to "EmpPass#123"
        )
        val emp1Res = mockMvc.perform(
            post("/api/v1/employees")
                .header("Authorization", "Bearer $hrToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(empPayload))
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.employeeCode").exists())
            .andReturn()
            .response
            .contentAsString
        val emp1Id = objectMapper.readTree(emp1Res)["id"].asText()

        // HR Admin creates a second employee in HR department
        val emp2Payload = empPayload + mapOf(
            "firstName" to "Meera",
            "workEmail" to "meera.iyer@test.local",
            "departmentId" to hrDeptId
        )
        val emp2Res = mockMvc.perform(
            post("/api/v1/employees")
                .header("Authorization", "Bearer $hrToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(emp2Payload))
        )
            .andExpect(status().isCreated)
            .andReturn()
            .response
            .contentAsString
        val emp2Id = objectMapper.readTree(emp2Res)["id"].asText()

        // Super Admin cannot update sensitive bank details (separation of duties)
        mockMvc.perform(
            put("/api/v1/employees/$emp1Id/sensitive")
                .header("Authorization", "Bearer $superToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("bankName" to "HDFC", "bankAccountNumber" to "1234567890")))
        ).andExpect(status().isForbidden)

        // Employee Aarav logs in: can view SELF, cannot view Meera (403), cannot view audit logs (403)
        val (empToken, _) = login("aarav.sharma@test.local", "EmpPass#123")

        mockMvc.perform(get("/api/v1/employees/$emp1Id").header("Authorization", "Bearer $empToken"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.workEmail").value("aarav.sharma@test.local"))

        mockMvc.perform(get("/api/v1/employees/$emp2Id").header("Authorization", "Bearer $empToken"))
            .andExpect(status().isForbidden)

        mockMvc.perform(get("/api/v1/audit-logs").header("Authorization", "Bearer $empToken"))
            .andExpect(status().isForbidden)

        // Audit log hash chain remains valid
        assertTrue(auditService.verifyChain())
    }
}

