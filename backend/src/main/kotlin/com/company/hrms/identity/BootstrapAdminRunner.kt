package com.company.hrms.identity

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant

/**
 * Bootstraps the initial Super Admin user ONLY when the users table is empty
 * AND both HRMS_BOOTSTRAP_ADMIN_EMAIL and HRMS_BOOTSTRAP_ADMIN_PASSWORD are provided.
 */
@Component
class BootstrapAdminRunner(
    private val userRepository: UserRepository,
    private val roleRepository: RoleRepository,
    private val userRoleRepository: UserRoleRepository,
    private val passwordEncoder: PasswordEncoder,
    private val clock: Clock,
    @Value("\${HRMS_BOOTSTRAP_ADMIN_EMAIL:}") private val adminEmail: String,
    @Value("\${HRMS_BOOTSTRAP_ADMIN_PASSWORD:}") private val adminPassword: String
) : ApplicationRunner {
    private val log = LoggerFactory.getLogger(javaClass)

    @Transactional
    override fun run(args: ApplicationArguments) {
        if (userRepository.count() > 0) return
        if (adminEmail.isBlank() || adminPassword.isBlank()) {
            log.info("No users exist and HRMS_BOOTSTRAP_ADMIN_EMAIL/PASSWORD not set; skipping admin bootstrap.")
            return
        }

        val superAdminRole = roleRepository.findByCode("SUPER_ADMIN")
            ?: error("SUPER_ADMIN role missing from database migrations")

        val now = Instant.now(clock)
        val user = userRepository.save(
            UserEntity(
                email = adminEmail.trim().lowercase(),
                passwordHash = passwordEncoder.encode(adminPassword),
                createdAt = now,
                updatedAt = now,
                passwordChangedAt = now
            )
        )
        userRoleRepository.save(UserRoleEntity(user = user, role = superAdminRole, createdAt = now))
        log.info("Bootstrapped initial SUPER_ADMIN account for {}", user.email)
    }
}

