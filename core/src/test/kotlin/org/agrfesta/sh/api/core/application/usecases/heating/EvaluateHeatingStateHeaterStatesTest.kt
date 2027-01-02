package org.agrfesta.sh.api.core.application.usecases.heating

import arrow.core.right
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.agrfesta.sh.api.core.application.ports.outbounds.TimeProvider
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasWithDevicesRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.ProviderDevicesFactory
import org.agrfesta.sh.api.core.application.ports.outbounds.home.HomeStateRefreshPublisher
import org.agrfesta.sh.api.core.application.readmodels.areas.AreaWithDevicesView
import org.agrfesta.sh.api.core.domain.areas.AreaTemperatureSetting
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.devices.Provider
import org.agrfesta.sh.api.core.domain.heating.ActuationOutcome
import org.agrfesta.sh.api.core.domain.heating.HeaterActionOutcome
import org.agrfesta.sh.api.core.domain.heating.HeaterCommand
import org.agrfesta.sh.api.core.domain.heating.HeatingEvaluationReport
import org.agrfesta.sh.api.domain.aSensor
import org.agrfesta.sh.api.domain.anActuator
import org.agrfesta.sh.api.domain.anAreaWithDevicesView
import org.agrfesta.sh.api.utils.FakeAreasRepository
import org.agrfesta.sh.api.utils.FakeDevicesRepository
import org.agrfesta.sh.api.utils.FakeHeaterStatesRepository
import org.agrfesta.sh.api.utils.FakeHeatingSettingsRepository
import org.agrfesta.sh.api.utils.FakeTemperatureSettingsRepository
import org.agrfesta.test.mothers.aThermoHygroDataValue
import org.junit.jupiter.api.Test
import java.time.LocalDateTime
import java.util.UUID

/** The state of each heater that a heating evaluation stores and signals to the dashboard clients. */
class EvaluateHeatingStateHeaterStatesTest {
    private val devicesRepository = FakeDevicesRepository()
    private val factory: ProviderDevicesFactory = mockk {
        every { provider } returns Provider.SWITCHBOT
    }
    private val areas = mutableListOf<AreaWithDevicesView>()
    private val areasWithDevicesRepository: AreasWithDevicesRepository = mockk {
        every { getAllAreasWithDevices() } answers { areas.toList().right() }
    }
    private val temperatureSettingsRepository = FakeTemperatureSettingsRepository(FakeAreasRepository())
    private val heatingSettings = FakeHeatingSettingsRepository().apply { givenEnabled(true) }
    private val timeProvider: TimeProvider = mockk {
        every { currentLocalDateTime() } returns LocalDateTime.of(2026, 12, 7, 12, 0)
    }
    private val heaterStates = FakeHeaterStatesRepository(devicesRepository)
    private val homeStateRefreshPublisher: HomeStateRefreshPublisher = mockk(relaxUnitFun = true)

    private val sut = EvaluateHeatingStateService(
        RegisteredDeviceDrivers(devicesRepository, listOf(factory)),
        areasWithDevicesRepository,
        aScheduleFinderWithoutProfiles(temperatureSettingsRepository),
        heatingSettings,
        timeProvider,
        HeatingActuationLock(),
        HeaterCommander(heaterStates, homeStateRefreshPublisher)
    )

    @Test fun `execute() stores the heater as on after a successful ON`() {
        // Given
        val heater = givenHeaterOfAnAreaThatRequiresHeating()

        // When
        sut.execute()

        // Then
        withClue("the heater should be stored as on once it executed ON") {
            heaterStates.storedStates() shouldBe mapOf(heater.uuid to true)
        }
    }

    @Test fun `execute() stores the heater as off after a successful OFF`() {
        // Given
        val heater = givenHeaterOfAnAreaAboveItsTarget()

        // When
        sut.execute()

        // Then
        withClue("the heater should be stored as off once it executed OFF") {
            heaterStates.storedStates() shouldBe mapOf(heater.uuid to false)
        }
    }

    @Test fun `execute() stores a heater without a heatable area as off after its OFF`() {
        // Given
        val heater = givenRegisteredHeater()

        // When
        sut.execute()

        // Then
        withClue("a heater turned off because it serves no heatable area should be stored as off") {
            heaterStates.storedStates() shouldBe mapOf(heater.uuid to false)
        }
    }

    @Test fun `execute() keeps the heater stored as on when its OFF fails`() {
        // Given
        val heater = givenHeaterOfAnAreaAboveItsTarget()
        heaterStates.givenState(heater.uuid, isOn = true)
        heater.givenOffFails()

        // When
        sut.execute()

        // Then
        withClue("a failed OFF should leave the stored state as the last successful command set it") {
            heaterStates.storedStates() shouldBe mapOf(heater.uuid to true)
        }
    }

    @Test fun `execute() keeps the heater stored as off when its ON fails`() {
        // Given
        val heater = givenHeaterOfAnAreaThatRequiresHeating()
        heaterStates.givenState(heater.uuid, isOn = false)
        heater.givenOnFails()

        // When
        sut.execute()

        // Then
        withClue("a failed ON should leave the stored state as the last successful command set it") {
            heaterStates.storedStates() shouldBe mapOf(heater.uuid to false)
        }
    }

    @Test fun `execute() publishes a home state refresh after storing the state of the heater`() {
        // Given
        val heater = givenHeaterOfAnAreaThatRequiresHeating()
        val statesAtRefresh = mutableListOf<Map<UUID, Boolean>>()
        every { homeStateRefreshPublisher.publish() } answers { statesAtRefresh += heaterStates.storedStates() }

        // When
        sut.execute()

        // Then
        withClue("the clients should be refreshed once, when the new state of the heater is already stored") {
            statesAtRefresh shouldBe listOf(mapOf(heater.uuid to true))
        }
    }

    @Test fun `execute() reports the command as issued and publishes no refresh when the state cannot be stored`() {
        // Given
        val notStored = givenHeaterOfAnAreaThatRequiresHeating()
        val stored = givenHeaterOfAnAreaThatRequiresHeating()
        heaterStates.givenSaveFails(notStored.uuid)

        // When
        val report = sut.execute()

        // Then
        withClue("the heater executed ON, so its command should be issued although its state is not stored") {
            report.shouldBeRight().shouldBeInstanceOf<HeatingEvaluationReport.Evaluated>()
                .heaters shouldContainExactlyInAnyOrder listOf(
                HeaterActionOutcome(notStored.uuid, HeaterCommand.ON, ActuationOutcome.Issued),
                HeaterActionOutcome(stored.uuid, HeaterCommand.ON, ActuationOutcome.Issued)
            )
        }
        withClue("the state of the other heater should be stored") {
            heaterStates.storedStates() shouldBe mapOf(stored.uuid to true)
        }
        withClue("the clients should be refreshed for the stored state only: the other changed nothing they see") {
            verify(exactly = 1) { homeStateRefreshPublisher.publish() }
        }
    }

    private fun givenRegisteredHeater(): FakeHeater {
        val heater = FakeHeater()
        val record = anActuator(uuid = heater.uuid)
        devicesRepository.givenDevice(record)
        every { factory.createDevice(record) } returns heater
        return heater
    }

    private fun givenHeaterOfAnAreaThatRequiresHeating() =
        givenHeaterOfAnArea(current = Temperature.of("18"), target = Temperature.of("21"))

    private fun givenHeaterOfAnAreaAboveItsTarget() =
        givenHeaterOfAnArea(current = Temperature.of("18"), target = Temperature.of("15"))

    private fun givenHeaterOfAnArea(current: Temperature, target: Temperature): FakeHeater {
        val heater = givenRegisteredHeater()
        val sensorRecord = aSensor()
        devicesRepository.givenDevice(sensorRecord)
        val sensor = sensorRecord.toSensorMockk(factory)
        every { sensor.fetchReadings() } returns aThermoHygroDataValue(temperature = current).right()
        val area = anAreaWithDevicesView(
            sensors = listOf(sensorRecord),
            actuators = listOf(devicesRepository.storedDevice(heater.uuid)!!)
        )
        areas += area
        temperatureSettingsRepository.givenSetting(AreaTemperatureSetting(area.uuid, target, emptySet()))
        return heater
    }
}
