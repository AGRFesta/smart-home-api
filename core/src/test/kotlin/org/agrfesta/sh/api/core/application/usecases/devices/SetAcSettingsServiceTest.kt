package org.agrfesta.sh.api.core.application.usecases.devices

import arrow.core.left
import arrow.core.right
import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.every
import io.mockk.mockk
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.AirConditioner
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.DeviceDriver
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.ProviderDevicesFactory
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.devices.AcMode
import org.agrfesta.sh.api.core.domain.devices.AcSettingsUpdate
import org.agrfesta.sh.api.core.domain.devices.Provider
import org.agrfesta.sh.api.core.domain.failures.AcProviderFailure
import org.agrfesta.sh.api.core.domain.failures.AcSettingRejected
import org.agrfesta.sh.api.core.domain.failures.AcSettingsStorageFailure
import org.agrfesta.sh.api.core.domain.failures.ActuatorOperationFailure
import org.agrfesta.sh.api.core.domain.failures.DeviceNotFound
import org.agrfesta.sh.api.core.domain.failures.InvalidAcSetting
import org.agrfesta.sh.api.core.domain.failures.NotAnAirConditioner
import org.agrfesta.sh.api.domain.aDevice
import org.agrfesta.sh.api.utils.FakeDevicesRepository
import org.junit.jupiter.api.Test
import java.util.UUID

class SetAcSettingsServiceTest {
    private val devicesRepository = FakeDevicesRepository()

    @Test
    fun `execute() builds the driver via the matching factory and applies the settings update`() {
        // Given
        val deviceId = UUID.randomUUID()
        val device = aDevice(uuid = deviceId, provider = Provider.HON)
        val update = AcSettingsUpdate(mode = AcMode.COOL, targetTemperature = Temperature.of("22"))
        // the stub only matches THIS update: the driver receiving it untouched is the contract
        val driver = mockk<AirConditioner> { every { updateSettings(update) } returns Unit.right() }
        val factory = mockk<ProviderDevicesFactory> {
            every { provider } returns Provider.HON
            every { createDevice(device) } returns driver
        }
        devicesRepository.givenDevice(device)
        val sut = SetAcSettingsService(devicesRepository, setOf(factory))

        // When / Then
        sut.execute(deviceId, update).shouldBeRight()
    }

    @Test
    fun `execute() returns DeviceNotFound when the device does not exist`() {
        // Given
        val deviceId = UUID.randomUUID()
        val sut = SetAcSettingsService(devicesRepository, deviceFactories = emptySet())

        // When
        val result = sut.execute(deviceId, anUpdate).shouldBeLeft()

        // Then
        result.shouldBeInstanceOf<DeviceNotFound>()
    }

    @Test
    fun `execute() returns AcSettingsStorageFailure when the device lookup hits a database error`() {
        // Given
        val deviceId = UUID.randomUUID()
        devicesRepository.givenDevice(aDevice(uuid = deviceId, provider = Provider.HON))
        devicesRepository.givenReadFails()
        val sut = SetAcSettingsService(devicesRepository, deviceFactories = emptySet())

        // When
        val result = sut.execute(deviceId, anUpdate).shouldBeLeft()

        // Then
        result.shouldBeInstanceOf<AcSettingsStorageFailure>()
    }

    @Test
    fun `execute() returns NotAnAirConditioner when no factory matches the device provider`() {
        // Given
        val deviceId = UUID.randomUUID()
        val device = aDevice(uuid = deviceId, provider = Provider.HON)
        val switchBotFactory = mockk<ProviderDevicesFactory> {
            every { provider } returns Provider.SWITCHBOT
        }
        devicesRepository.givenDevice(device)
        val sut = SetAcSettingsService(devicesRepository, setOf(switchBotFactory))

        // When
        val result = sut.execute(deviceId, anUpdate).shouldBeLeft()

        // Then
        result shouldBe NotAnAirConditioner
    }

    @Test
    fun `execute() returns NotAnAirConditioner when the built driver is not an air conditioner`() {
        // Given
        val deviceId = UUID.randomUUID()
        val device = aDevice(uuid = deviceId, provider = Provider.HON)
        val nonAcDriver = mockk<DeviceDriver>()
        val factory = mockk<ProviderDevicesFactory> {
            every { provider } returns Provider.HON
            every { createDevice(device) } returns nonAcDriver
        }
        devicesRepository.givenDevice(device)
        val sut = SetAcSettingsService(devicesRepository, setOf(factory))

        // When
        val result = sut.execute(deviceId, anUpdate).shouldBeLeft()

        // Then
        result shouldBe NotAnAirConditioner
    }

    @Test
    fun `execute() returns InvalidAcSetting surfacing the reason when the driver rejects the setting`() {
        // Given
        val deviceId = UUID.randomUUID()
        val device = aDevice(uuid = deviceId, provider = Provider.HON)
        val rejection = object : AcSettingRejected {
            override val reason: String = "Value '35' for 'tempSel' is out of the admitted range"
        }
        val driver = mockk<AirConditioner> { every { updateSettings(anUpdate) } returns rejection.left() }
        val factory = mockk<ProviderDevicesFactory> {
            every { provider } returns Provider.HON
            every { createDevice(device) } returns driver
        }
        devicesRepository.givenDevice(device)
        val sut = SetAcSettingsService(devicesRepository, setOf(factory))

        // When
        val result = sut.execute(deviceId, anUpdate).shouldBeLeft()

        // Then
        withClue("a validation rejection is the client's error, with its readable reason") {
            result shouldBe InvalidAcSetting("Value '35' for 'tempSel' is out of the admitted range")
        }
    }

    @Test
    fun `execute() returns AcProviderFailure surfacing the driver failure when the write fails`() {
        // Given
        val deviceId = UUID.randomUUID()
        val device = aDevice(uuid = deviceId, provider = Provider.HON)
        val driver = mockk<AirConditioner> { every { updateSettings(anUpdate) } returns BoomFailure.left() }
        val factory = mockk<ProviderDevicesFactory> {
            every { provider } returns Provider.HON
            every { createDevice(device) } returns driver
        }
        devicesRepository.givenDevice(device)
        val sut = SetAcSettingsService(devicesRepository, setOf(factory))

        // When
        val result = sut.execute(deviceId, anUpdate).shouldBeLeft()

        // Then
        val failure = result.shouldBeInstanceOf<AcProviderFailure>()
        withClue("the driver's human-readable cause should surface, never a debug toString") {
            failure.message shouldBe "provider exploded"
        }
    }

    companion object {
        private val anUpdate = AcSettingsUpdate(mode = AcMode.COOL)

        /** A driver failure carrying its human-readable cause, as an adapter would produce it. */
        private data object BoomFailure : ActuatorOperationFailure {
            override val message: String = "provider exploded"
        }
    }
}
