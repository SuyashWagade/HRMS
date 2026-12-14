package com.company.hrms

import com.company.hrms.identity.UserRepository
import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.http.MediaType
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import com.company.hrms.identity.RoleRepository
import com.company.hrms.identity.UserEntity
import com.company.hrms.identity.UserRoleEntity
import com.company.hrms.identity.UserRoleRepository
import java.util.UUID

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class Phase4AttendanceIntegrationTest {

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

    private val branchId = UUID.fromString("00000000-0000-0000-0000-000000000010")
    private val engDeptId = UUID.fromString("00000000-0000-0000-0000-000000000101")
    private val sweDesigId = UUID.fromString("00000000-0000-0000-0000-000000000201")

    @BeforeEach
    fun setupHr() {
        val email = "hr.phase4@test.local"
        if (!userRepository.existsByEmailIgnoreCase(email)) {
            val role = roleRepository.findByCode("HR_ADMIN")!!
            val user = userRepository.save(UserEntity(email = email, passwordHash = passwordEncoder.encode("HrPass#123")))
            userRoleRepository.save(UserRoleEntity(user = user, role = role))
        }
    }

    private fun login(email: String, password: String): String {
        val res = mockMvc.perform(
            post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("email" to email, "password" to password)))
        ).andExpect(status().isOk).andReturn().response.contentAsString
        return objectMapper.readTree(res)["accessToken"].asText()
    }

    @Test
    fun `duplicate clientEventId is idempotent and invalid OUT sequence is rejected with 422`() {
        val hrToken = login("hr.phase4@test.local", "HrPass#123")

        mockMvc.perform(
            post("/api/v1/employees")
                .header("Authorization", "Bearer $hrToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf(
                            "firstName" to "Rohan",
                            "lastName" to "Patil",
                            "workEmail" to "rohan.patil@test.local",
                            "phoneNumber" to "9833333333",
                            "branchId" to branchId,
                            "departmentId" to engDeptId,
                            "designationId" to sweDesigId,
                            "employmentType" to "FULL_TIME",
                            "status" to "CONFIRMED",
                            "dateOfJoining" to "2026-01-15",
                            "initialPassword" to "EmpPass#123"
                        )
                    )
                )
        ).andExpect(status().isCreated)

        val empToken = login("rohan.patil@test.local", "EmpPass#123")

        // OUT without IN must fail with 422
        mockMvc.perform(
            post("/api/v1/attendance/punches")
                .header("Authorization", "Bearer $empToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf("clientEventId" to UUID.randomUUID(), "punchType" to "OUT")
                    )
                )
        ).andExpect(status().isUnprocessableEntity)

        // First IN punch with offline flag -> PENDING + MISSING_PUNCH + OFFLINE_REVIEW
        val eventId = UUID.randomUUID()
        mockMvc.perform(
            post("/api/v1/attendance/punches")
                .header("Authorization", "Bearer $empToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf(
                            "clientEventId" to eventId,
                            "punchType" to "IN",
                            "isOffline" to true,
                            "deviceTime" to "2026-04-06T03:45:00Z"
                        )
                    )
                )
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.daily.status").value("PENDING"))
            .andExpect(jsonPath("$.punches.length()").value(1))

        // Retry with same clientEventId -> idempotent, still 1 punch
        mockMvc.perform(
            post("/api/v1/attendance/punches")
                .header("Authorization", "Bearer $empToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf("clientEventId" to eventId, "punchType" to "IN")
                    )
                )
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.punches.length()").value(1))
    }
}

