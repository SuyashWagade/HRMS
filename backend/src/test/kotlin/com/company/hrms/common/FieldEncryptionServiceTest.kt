package com.company.hrms.common

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class FieldEncryptionServiceTest {

    private val service = FieldEncryptionService("test-encryption-key-32-bytes-long!")

    @Test
    fun `encrypt and decrypt roundtrip preserves plaintext and uses random IV`() {
        val pan = "ABCDE1234F"
        val enc1 = service.encrypt(pan)
        val enc2 = service.encrypt(pan)

        assertNotNull(enc1)
        assertNotEquals(pan, enc1)
        assertNotEquals(enc1, enc2)
        assertEquals(pan, service.decrypt(enc1))
        assertEquals(pan, service.decrypt(enc2))
    }

    @Test
    fun `maskLastFour hides all but last four characters`() {
        assertEquals("******1234", service.maskLastFour("9876541234"))
        assertEquals("****", service.maskLastFour("123"))
        assertNull(service.maskLastFour(null))
    }
}

