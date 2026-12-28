package org.agrfesta.sh.api.core.application.usecases.heating

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.ProviderDevicesFactory
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingEvaluationRequester
import org.agrfesta.sh.api.core.application.ports.outbounds.home.HomeStateRefreshPublisher
import org.agrfesta.sh.api.core.domain.devices.ActuatorStatus
import org.agrfesta.sh.api.core.domain.devices.Provider
import org.agrfesta.sh.api.core.domain.failures.DevicesUnavailable
import org.agrfesta.sh.api.core.domain.failures.HeatingEnabledStorageFailure
import org.agrfesta.sh.api.core.domain.heating.SetHeatingEnabledReport
import org.agrfesta.sh.api.domain.anActuator
import org.agrfesta.sh.api.utils.FakeDevicesRepository
import org.agrfesta.sh.api.utils.FakeHeaterStatesRepository
import org.agrfesta.sh.api.utils.FakeHeatingSettingsRepository
import org.junit.jupiter.api.Test
import java.util.UUID

class SetHeatingEnabledServiceTest {
    private val heatingSettings = FakeHeatingSettingsRepository()
    private val homeStateRefreshPublisher: HomeStateRefreshPublisher = mockk(relaxUnitFun = true)
    private val devicesRepository = FakeDevicesRepository()
    private val factory: ProviderDevicesFactory = mockk {
        every { provider } returns Provider.SWITCHBOT
    }
    private val heatingEvaluationRequester: HeatingEvaluationRequester = mockk(relaxUnitFun = true)
    private val heaterStates = FakeHeaterStatesRepository(devicesRepository)
    private val sut = SetHeatingEnabledService(
        heatingSettings,
        homeStateRefreshPublisher,
        RegisteredDeviceDrivers(devicesRepository, listOf(factory)),
        HeatingActuationLock(),
        heatingEvaluationRequester,
        HeaterCommander(heaterStates, homeStateRefreshPublisher)
    )

    @Test fun `execute() requests a heating evaluation after enabling heating`() {
        // Given
        heatingSettings.givenEnabled(false)

        // When
        sut.execute(true)

        // Then
        verify(exactly = 1) { heatingEvaluationRequester.request() }
    }

    @Test fun `execute() requests no heating evaluation when enabling heating cannot be saved`() {
        // Given
        heatingSettings.givenEnabled(false)
        heatingSettings.givenWriteFails()

        // When
        val result = sut.execute(true)

        // Then
        result.shouldBeLeft() shouldBe HeatingEnabledStorageFailure
        verify(exactly = 0) { heatingEvaluationRequester.request() }
    }

    @Test fun `execute() saves the heating flag as enabled when heating is enabled`() {
        // Given
        heatingSettings.givenEnabled(false)

        // When
        val result = sut.execute(true)

        // Then
        result.shouldBeRight()
        withClue("the heating flag should be saved as enabled") {
            heatingSettings.storedEnabled() shouldBe true
        }
    }

    @Test fun `execute() saves the heating flag as disabled when heating is disabled`() {
        // Given
        heatingSettings.givenEnabled(true)

        // When
        val result = sut.execute(false)

        // Then
        result.shouldBeRight()
        withClue("the heating flag should be saved as disabled") {
            heatingSettings.storedEnabled() shouldBe false
        }
    }

    @Test fun `execute() publishes exactly one home state refresh after saving the flag`() {
        // Given
        heatingSettings.givenEnabled(false)

        // When
        sut.execute(true)

        // Then
        verify(exactly = 1) { homeStateRefreshPublisher.publish() }
    }

    @Test
    fun `execute() returns HeatingEnabledStorageFailure, keeps the flag and does not publish when the save fails`() {
        // Given
        heatingSettings.givenEnabled(true)
        heatingSettings.givenWriteFails()

        // When
        val result = sut.execute(false)

        // Then
        result.shouldBeLeft() shouldBe HeatingEnabledStorageFailure
        withClue("the heating flag should keep its previous value when the save fails") {
            heatingSettings.storedEnabled() shouldBe true
        }
        withClue("connected clients should receive no update when nothing changed") {
            verify(exactly = 0) { homeStateRefreshPublisher.publish() }
        }
    }

    @Test fun `execute() sends OFF once to every registered heater when heating is disabled`() {
        // Given
        heatingSettings.givenEnabled(true)
        val h1 = givenRegisteredHeater()
        val h2 = givenRegisteredHeater()

        // When
        val result = sut.execute(false)

        // Then
        result.shouldBeRight() shouldBe SetHeatingEnabledReport(failedHeaters = emptySet())
        withClue("the heating flag should be saved as disabled before the heaters are turned off") {
            heatingSettings.storedEnabled() shouldBe false
        }
        withClue("every registered heater should receive exactly one OFF") {
            h1.commands shouldBe listOf(HeaterCommandSent.OFF)
            h2.commands shouldBe listOf(HeaterCommandSent.OFF)
        }
    }

    @Test fun `execute() sends no command to the heaters when heating is enabled`() {
        // Given
        heatingSettings.givenEnabled(false)
        val heater = givenRegisteredHeater()

        // When
        sut.execute(true)

        // Then
        withClue("enabling heating should leave the heaters to the next heating evaluation") {
            heater.commands shouldBe emptyList()
        }
    }

    @Test fun `execute() sends no command to the heaters when the flag cannot be saved`() {
        // Given
        heatingSettings.givenEnabled(true)
        heatingSettings.givenWriteFails()
        val heater = givenRegisteredHeater()

        // When
        val result = sut.execute(false)

        // Then
        result.shouldBeLeft() shouldBe HeatingEnabledStorageFailure
        withClue("a heater should stay as it is when the heating flag still says enabled") {
            heater.commands shouldBe emptyList()
        }
    }

    @Test fun `execute() turns off the other heaters and reports the heater whose OFF fails`() {
        // Given
        heatingSettings.givenEnabled(true)
        val h1 = givenRegisteredHeater()
        val h2 = givenRegisteredHeater()
        h2.givenOffFails()

        // When
        val result = sut.execute(false)

        // Then
        withClue("the heater whose OFF failed should be reported in failedHeaters") {
            result.shouldBeRight() shouldBe SetHeatingEnabledReport(failedHeaters = setOf(h2.uuid))
        }
        withClue("a failed OFF should not stop the OFF of the other heaters") {
            h1.commands shouldBe listOf(HeaterCommandSent.OFF)
        }
    }

    @Test fun `execute() turns off the other heaters and reports the heater whose OFF throws`() {
        // Given
        heatingSettings.givenEnabled(true)
        val h1 = givenRegisteredHeater()
        val h2 = givenRegisteredHeater()
        h2.givenOffThrows()

        // When
        val result = sut.execute(false)

        // Then
        withClue("a heater whose driver throws on OFF should be reported in failedHeaters") {
            result.shouldBeRight() shouldBe SetHeatingEnabledReport(failedHeaters = setOf(h2.uuid))
        }
        withClue("an exception from one driver should not stop the OFF of the other heaters") {
            h1.commands shouldBe listOf(HeaterCommandSent.OFF)
        }
    }

    @Test fun `execute() sends OFF again to every heater, also to one already off, when heating is disabled again`() {
        // Given
        heatingSettings.givenEnabled(false)
        val h1 = givenRegisteredHeater(status = ActuatorStatus.OFF)
        val h2 = givenRegisteredHeater(status = ActuatorStatus.ON)

        // When
        sut.execute(false)
        sut.execute(false)

        // Then
        withClue("each disable should send OFF to every heater, whatever its status, so the caller can retry") {
            h1.commands shouldBe listOf(HeaterCommandSent.OFF, HeaterCommandSent.OFF)
            h2.commands shouldBe listOf(HeaterCommandSent.OFF, HeaterCommandSent.OFF)
        }
    }

    @Test fun `execute() keeps the flag saved and returns DevicesUnavailable when the devices cannot be read`() {
        // Given
        heatingSettings.givenEnabled(true)
        val heater = givenRegisteredHeater()
        devicesRepository.givenReadFails()

        // When
        val result = sut.execute(false)

        // Then
        withClue("the result should say that the heaters were not turned off") {
            result.shouldBeLeft() shouldBe DevicesUnavailable
        }
        withClue("the heating flag should stay saved as disabled") {
            heatingSettings.storedEnabled() shouldBe false
        }
        withClue("connected clients should receive the saved flag") {
            verify(exactly = 1) { homeStateRefreshPublisher.publish() }
        }
        withClue("no heater should receive OFF when the registered heaters are unknown") {
            heater.commands shouldBe emptyList()
        }
    }

    @Test fun `execute() stores the heater as off when heating is disabled and its OFF succeeds`() {
        // Given
        heatingSettings.givenEnabled(true)
        val heater = givenRegisteredHeater()
        heaterStates.givenState(heater.uuid, isOn = true)

        // When
        sut.execute(false)

        // Then
        withClue("the heater should be stored as off once it executed the OFF of the disable") {
            heaterStates.storedStates() shouldBe mapOf(heater.uuid to false)
        }
    }

    @Test fun `execute() keeps the heater stored as on when heating is disabled and its OFF fails`() {
        // Given
        heatingSettings.givenEnabled(true)
        val heater = givenRegisteredHeater()
        heaterStates.givenState(heater.uuid, isOn = true)
        heater.givenOffFails()

        // When
        sut.execute(false)

        // Then
        withClue("a failed OFF should leave the stored state as the last successful command set it") {
            heaterStates.storedStates() shouldBe mapOf(heater.uuid to true)
        }
    }

    @Test fun `execute() publishes a home state refresh after storing the heater as off when heating is disabled`() {
        // Given
        heatingSettings.givenEnabled(true)
        val heater = givenRegisteredHeater()
        heaterStates.givenState(heater.uuid, isOn = true)
        val statesAtRefresh = mutableListOf<Map<UUID, Boolean>>()
        every { homeStateRefreshPublisher.publish() } answers { statesAtRefresh += heaterStates.storedStates() }

        // When
        sut.execute(false)

        // Then
        withClue("the clients should be refreshed for the saved flag, then for the stored state of the heater") {
            statesAtRefresh shouldBe listOf(mapOf(heater.uuid to true), mapOf(heater.uuid to false))
        }
    }

    private fun givenRegisteredHeater(status: ActuatorStatus = ActuatorStatus.ON): FakeHeater {
        val heater = FakeHeater(status = status)
        val record = anActuator(uuid = heater.uuid)
        devicesRepository.givenDevice(record)
        every { factory.createDevice(record) } returns heater
        return heater
    }
}
