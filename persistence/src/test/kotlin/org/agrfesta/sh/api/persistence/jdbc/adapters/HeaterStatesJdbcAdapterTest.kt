package org.agrfesta.sh.api.persistence.jdbc.adapters

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.matchers.shouldBe
import io.mockk.every
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.DevicesRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeaterStatesRepository
import org.agrfesta.sh.api.core.domain.failures.HeaterStatesRepositoryError
import org.agrfesta.sh.api.utils.HeaterStatesRepositoryContract
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataAccessException
import java.time.Instant
import java.util.UUID

class HeaterStatesJdbcAdapterTest : AbstractJdbcAdapterTest() {

    @Autowired private lateinit var sut: HeaterStatesJdbcAdapter
    @Autowired private lateinit var devicesAdapter: DevicesJdbcAdapter

    @BeforeEach
    fun stubDeviceCreationInstant() {
        every { timeProvider.now() } returns Instant.now()
    }

    @Nested
    inner class Contract : HeaterStatesRepositoryContract() {
        override val sut: HeaterStatesRepository get() = this@HeaterStatesJdbcAdapterTest.sut
        override val devices: DevicesRepository get() = devicesAdapter
    }

    // save()

    @Test
    fun `save() Returns HeaterStatesRepositoryError on a database error`() {
        // Given
        every { heaterStatesRepo.save(any(), any()) } throws object : DataAccessException("db error") {}

        // When
        val result = sut.save(UUID.randomUUID(), isOn = true)

        // Then
        result.shouldBeLeft() shouldBe HeaterStatesRepositoryError
    }

    // findAll()

    @Test
    fun `findAll() Returns HeaterStatesRepositoryError on a database error`() {
        // Given
        every { heaterStatesRepo.findAll() } throws object : DataAccessException("db error") {}

        // When
        val result = sut.findAll()

        // Then
        result.shouldBeLeft() shouldBe HeaterStatesRepositoryError
    }
}
