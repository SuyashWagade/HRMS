package com.company.hrms

import com.company.hrms.approval.*
import com.company.hrms.identity.*
import com.company.hrms.notification.NotificationRepository
import com.company.hrms.notification.OutboxProcessor
import com.company.hrms.shift.ShiftService
import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.jupiter.api.Assertions.*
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
class Phase3ApprovalShiftNotificationTest {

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
    @Autowired lateinit var approvalService: ApprovalService
    @Autowired lateinit var outboxProcessor: OutboxProcessor
    @Autowired lateinit var notificationRepository: NotificationRepository
    @Autowired lateinit var shiftService: ShiftService

    private val branchId = UUID.fromString("00000000-0000-0000-0000-000000000010")
    private val engDeptId = UUID.fromString("00000000-0000-0000-0000-000000000101")
    private val sweDesigId = UUID.fromString("00000000-0000-0000-0000-000000000201")
    private val emDesigId = UUID.fromString("00000000-0000-0000-0000-000000000202")

    @BeforeEach
    fun setupUsers() {
        createUserIfMissing("hr.phase3@test.local", "HrPass#123", "HR_ADMIN")
    }

    private fun createUserIfMissing(email: String, rawPass: String, roleCode: String): UserEntity {
        userRepository.findByEmailIgnoreCase(email)?.let { return it }
        val role = roleRepository.findByCode(roleCode)!!
        val user = userRepository.save(UserEntity(email = email, passwordHash = passwordEncoder.encode(rawPass)))
        userRoleRepository.save(UserRoleEntity(user = user, role = role))
        return user
    }

    private fun login(email: String, password: String): String {
        val body = objectMapper.writeValueAsString(mapOf("email" to email, "password" to password))
        val res = mockMvc.perform(
            post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(body)
        ).andExpect(status().isOk).andReturn().response.contentAsString
        return objectMapper.readTree(res)["accessToken"].asText()
    }

    @Test
    fun `multi-level approval enforces snapshot isolation, blocks self-approval, and dispatches outbox notifications`() {
        val hrToken = login("hr.phase3@test.local", "HrPass#123")

        // Create Manager
        val mgrRes = mockMvc.perform(
            post("/api/v1/employees")
                .header("Authorization", "Bearer $hrToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf(
                            "firstName" to "Vikram",
                            "lastName" to "Rao",
                            "workEmail" to "vikram.mgr@test.local",
                            "phoneNumber" to "9811111111",
                            "branchId" to branchId,
                            "departmentId" to engDeptId,
                            "designationId" to emDesigId,
                            "employmentType" to "FULL_TIME",
                            "status" to "CONFIRMED",
                            "dateOfJoining" to "2025-01-10",
                            "initialPassword" to "MgrPass#123"
                        )
                    )
                )
        ).andExpect(status().isCreated).andReturn().response.contentAsString
        val mgrEmpId = UUID.fromString(objectMapper.readTree(mgrRes)["id"].asText())
        val mgrUser = userRepository.findByEmailIgnoreCase("vikram.mgr@test.local")!!
        val deptMgrRole = roleRepository.findByCode("DEPT_MANAGER")!!
        userRoleRepository.save(UserRoleEntity(user = mgrUser, role = deptMgrRole))

        // Create Employee reporting to Vikram
        val empRes = mockMvc.perform(
            post("/api/v1/employees")
                .header("Authorization", "Bearer $hrToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf(
                            "firstName" to "Neha",
                            "lastName" to "Kulkarni",
                            "workEmail" to "neha.emp@test.local",
                            "phoneNumber" to "9822222222",
                            "branchId" to branchId,
                            "departmentId" to engDeptId,
                            "designationId" to sweDesigId,
                            "reportingManagerId" to mgrEmpId,
                            "employmentType" to "FULL_TIME",
                            "status" to "CONFIRMED",
                            "dateOfJoining" to "2026-01-10",
                            "initialPassword" to "EmpPass#123"
                        )
                    )
                )
        ).andExpect(status().isCreated).andReturn().response.contentAsString
        val empId = UUID.fromString(objectMapper.readTree(empRes)["id"].asText())
        val empUser = userRepository.findByEmailIgnoreCase("neha.emp@test.local")!!

        // Submit OVERTIME request (2-step workflow: DIRECT_MANAGER -> HR_ADMIN)
        val instance = approvalService.submitRequest(
            requestType = RequestType.OVERTIME,
            entityId = UUID.randomUUID(),
            requesterEmployeeId = empId,
            requesterUserId = empUser.id
        )
        assertEquals(ApprovalStatus.PENDING, instance.status)
        assertEquals(mgrUser.id, instance.currentApproverUserId)

        // Modify live OVERTIME workflow to autoApprove=true; in-flight instance must keep its 2-step snapshot
        mockMvc.perform(
            post("/api/v1/approvals/workflows")
                .header("Authorization", "Bearer $hrToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf(
                            "requestType" to "OVERTIME",
                            "name" to "Auto-Approve Override",
                            "autoApprove" to true,
                            "steps" to emptyList<Any>()
                        )
                    )
                )
        ).andExpect(status().isOk)

        val empToken = login("neha.emp@test.local", "EmpPass#123")
        // Self-approval must be rejected with 403
        mockMvc.perform(
            post("/api/v1/approvals/${instance.id}/act")
                .header("Authorization", "Bearer $empToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("action" to "APPROVED")))
        ).andExpect(status().isForbidden)

        // Manager approves step 1 -> advances to step 2 (HR_ADMIN) because of snapshot!
        val mgrToken = login("vikram.mgr@test.local", "MgrPass#123")
        mockMvc.perform(
            post("/api/v1/approvals/${instance.id}/act")
                .header("Authorization", "Bearer $mgrToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("action" to "APPROVED", "comment" to "Valid OT")))
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.status").value("PENDING"))
            .andExpect(jsonPath("$.currentStepOrder").value(2))

        // HR Admin approves step 2 -> final APPROVED
        mockMvc.perform(
            post("/api/v1/approvals/${instance.id}/act")
                .header("Authorization", "Bearer $hrToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("action" to "APPROVED")))
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.status").value("APPROVED"))

        // Process outbox events -> Neha receives notification
        outboxProcessor.processPendingEvents()
        val unread = notificationRepository.countByUserIdAndIsReadFalse(empUser.id)
        assertTrue(unread >= 1)
    }

    @Test
    fun `shift exceeding 48h per week returns compliance warning and holiday calendar works`() {
        val hrToken = login("hr.phase3@test.local", "HrPass#123")

        // Create a 6-day 9h-actual-work shift (54h/week > 48h/week)
        mockMvc.perform(
            post("/api/v1/shifts")
                .header("Authorization", "Bearer $hrToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf(
                            "code" to "HEAVY-6D",
                            "name" to "Heavy 6-Day Shift",
                            "shiftType" to "FIXED",
                            "startTime" to "09:00:00",
                            "endTime" to "19:00:00",
                            "checkInWindowStart" to "09:00:00",
                            "checkInWindowEnd" to "09:15:00",
                            "requiredNetMinutes" to 600,
                            "paidLunchMinutes" to 60,
                            "weeklyOffDays" to "SUNDAY",
                            "isNightShift" to false
                        )
                    )
                )
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.complianceWarnings[0]").exists())

        // Create Holiday Calendar & Holiday
        val calRes = mockMvc.perform(
            post("/api/v1/holidays/calendars")
                .header("Authorization", "Bearer $hrToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf(
                            "name" to "Maharashtra 2026",
                            "year" to 2026,
                            "branchId" to branchId,
                            "stateName" to "Maharashtra",
                            "isDefault" to true
                        )
                    )
                )
        ).andExpect(status().isCreated).andReturn().response.contentAsString
        val calId = objectMapper.readTree(calRes)["id"].asText()

        mockMvc.perform(
            post("/api/v1/holidays/calendars/$calId/items")
                .header("Authorization", "Bearer $hrToken")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        mapOf(
                            "holidayDate" to "2026-05-01",
                            "name" to "Maharashtra Day",
                            "holidayType" to "STATE",
                            "isOptional" to false
                        )
                    )
                )
        ).andExpect(status().isCreated)
    }
}

