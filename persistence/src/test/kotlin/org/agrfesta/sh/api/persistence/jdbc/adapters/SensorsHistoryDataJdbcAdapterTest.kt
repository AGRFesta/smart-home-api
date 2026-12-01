package org.agrfesta.sh.api.persistence.jdbc.adapters

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.matchers.shouldBe
import io.mockk.every
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.DevicesRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.sensors.SensorsHistoryDataRepository
import org.agrfesta.sh.api.core.domain.failures.SensorHistoryRepositoryError
import org.agrfesta.sh.api.utils.SensorsHistoryDataRepositoryContract
import org.agrfesta.test.mothers.aRandomHumidity
import org.agrfesta.test.mothers.aRandomTemperature
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataAccessException
import java.time.Instant
import java.util.*

class SensorsHistoryDataJdbcAdapterTest : AbstractJdbcAdapterTest() {

    @Autowired private lateinit var sut: SensorsHistoryDataJdbcAdapter
    @Autowired private lateinit var devicesAdapter: DevicesJdbcAdapter

    @Nested
    inner class Contract : SensorsHistoryDataRepositoryContract() {
        override val sut: SensorsHistoryDataRepository get() = this@SensorsHistoryDataJdbcAdapterTest.sut
        override val devices: DevicesRepository get() = devicesAdapter

        @BeforeEach
        fun stubDeviceCreationInstant() {
            every { timeProvider.now() } returns Instant.now()
        }
    }

    @Test
    fun `persistTemperature() Returns SensorHistoryRepositoryError on database error`() {
        every { historyDataRepository.persist(any(), any(), any(), any()) } throws
            object : DataAccessException("db error") {}

        sut.persistTemperature(UUID.randomUUID(), Instant.now(), aRandomTemperature())
            .shouldBeLeft()
            .shouldBe(SensorHistoryRepositoryError)
    }

    @Test
    fun `persistHumidity() Returns SensorHistoryRepositoryError on database error`() {
        every { historyDataRepository.persist(any(), any(), any(), any()) } throws
            object : DataAccessException("db error") {}

        sut.persistHumidity(UUID.randomUUID(), Instant.now(), aRandomHumidity())
            .shouldBeLeft()
            .shouldBe(SensorHistoryRepositoryError)
    }

    @Test
    fun `findBySensor() Returns SensorHistoryRepositoryError on database error`() {
        every { historyDataRepository.findAllBySensorUuid(any()) } throws
            object : DataAccessException("db error") {}

        sut.findBySensor(UUID.randomUUID())
            .shouldBeLeft()
            .shouldBe(SensorHistoryRepositoryError)
    }
}
