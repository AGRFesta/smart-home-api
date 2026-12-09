package org.agrfesta.sh.api.persistence.jdbc.adapters

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.matchers.shouldBe
import io.mockk.every
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.DevicesRepository
import org.agrfesta.sh.api.core.domain.devices.DeviceStatus
import org.agrfesta.sh.api.core.domain.failures.DeviceRepositoryError
import org.agrfesta.sh.api.domain.aProviderDeviceData
import org.agrfesta.sh.api.utils.DevicesRepositoryContract
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataAccessResourceFailureException
import java.time.Instant
import java.util.*

class DevicesJdbcAdapterTest : AbstractJdbcAdapterTest() {

    @Autowired private lateinit var sut: DevicesJdbcAdapter

    @Nested
    inner class Contract : DevicesRepositoryContract() {
        override val sut: DevicesRepository get() = this@DevicesJdbcAdapterTest.sut

        @BeforeEach
        fun stubCreationAndUpdateInstant() {
            every { timeProvider.now() } returns Instant.now()
        }
    }

    // getDeviceById()

    @Test
    fun `getDeviceById() Returns DeviceRepositoryError when fails to fetch device`() {
        every { timeProvider.now() } returns Instant.now()
        val deviceId = UUID.randomUUID()
        val failure = DataAccessResourceFailureException("device fetching failure")
        every { devicesRepo.findDeviceById(deviceId) } throws failure

        sut.getDeviceById(deviceId)
            .shouldBeLeft()
            .shouldBe(DeviceRepositoryError)
    }

    // getAll()

    @Test
    fun `getAll() Returns DeviceRepositoryError when fails to fetch devices`() {
        every { timeProvider.now() } returns Instant.now()
        val failure = DataAccessResourceFailureException("devices fetching failure")
        every { devicesRepo.getAll() } throws failure

        sut.getAll()
            .shouldBeLeft()
            .shouldBe(DeviceRepositoryError)
    }

    // getDevices()

    @Test
    fun `getDevices() Returns DeviceRepositoryError when fails to fetch devices`() {
        every { timeProvider.now() } returns Instant.now()
        val failure = DataAccessResourceFailureException("devices fetching failure")
        every { devicesRepo.findDevices(any(), any()) } throws failure

        sut.getDevices()
            .shouldBeLeft()
            .shouldBe(DeviceRepositoryError)
    }

    // create()

    @Test
    fun `create() Returns DeviceRepositoryError when fails to persist device`() {
        every { timeProvider.now() } returns Instant.now()
        val device = aProviderDeviceData()
        val failure = DataAccessResourceFailureException("device creation failure")
        every { devicesRepo.persist(any(), any(), any()) } throws failure

        sut.create(UUID.randomUUID(), device)
            .shouldBeLeft()
            .shouldBe(DeviceRepositoryError)
    }

    // update()

    @Test
    fun `update() Returns DeviceRepositoryError when fails to update device`() {
        every { timeProvider.now() } returns Instant.now()
        val data = aProviderDeviceData()
        val deviceId = UUID.randomUUID()
        devicesRepo.persist(deviceId, data)
        val failure = DataAccessResourceFailureException("device update failure")
        every { devicesRepo.update(any(), any(), any(), any()) } throws failure

        sut.update(deviceId, data.name, DeviceStatus.DETACHED, data.model)
            .shouldBeLeft()
            .shouldBe(DeviceRepositoryError)
    }
}
