package org.agrfesta.sh.api.core.application.usecases.heating

import arrow.core.right
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.agrfesta.sh.api.core.application.ports.outbounds.TimeProvider
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasWithDevicesRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.ProviderDevicesFactory
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingEvaluationRequester
import org.agrfesta.sh.api.core.application.ports.outbounds.home.HomeStateRefreshPublisher
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.devices.Provider
import org.agrfesta.sh.api.domain.aSensor
import org.agrfesta.sh.api.domain.anActuator
import org.agrfesta.sh.api.domain.anAreaTemperatureSetting
import org.agrfesta.sh.api.domain.anAreaWithDevicesView
import org.agrfesta.sh.api.utils.FakeAreasRepository
import org.agrfesta.sh.api.utils.FakeDevicesRepository
import org.agrfesta.sh.api.utils.FakeHeatingSettingsRepository
import org.agrfesta.sh.api.utils.FakeTemperatureSettingsRepository
import org.agrfesta.test.mothers.aThermoHygroDataValue
import org.junit.jupiter.api.Test
import java.time.LocalDateTime
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS
import kotlin.concurrent.thread

/** A heating disable requested while a heating evaluation is in progress takes effect after it. */
class HeatingDisableDuringEvaluationTest {
    private val heatingSettings = FakeHeatingSettingsRepository()
    private val devicesRepository = FakeDevicesRepository()
    private val factory: ProviderDevicesFactory = mockk {
        every { provider } returns Provider.SWITCHBOT
    }
    private val areasWithDevicesRepository: AreasWithDevicesRepository = mockk()
    private val temperatureSettingsRepository = FakeTemperatureSettingsRepository(FakeAreasRepository())
    private val timeProvider: TimeProvider = mockk()
    private val homeStateRefreshPublisher: HomeStateRefreshPublisher = mockk(relaxUnitFun = true)

    private val registeredDeviceDrivers = RegisteredDeviceDrivers(devicesRepository, listOf(factory))
    private val heatingActuationLock = HeatingActuationLock()
    private val evaluation = EvaluateHeatingStateService(
        registeredDeviceDrivers,
        areasWithDevicesRepository,
        aScheduleFinderWithoutProfiles(temperatureSettingsRepository),
        heatingSettings,
        timeProvider,
        heatingActuationLock,
        aHeaterCommander(devicesRepository)
    )
    private val disable = SetHeatingEnabledService(
        heatingSettings,
        homeStateRefreshPublisher,
        registeredDeviceDrivers,
        heatingActuationLock,
        mockk<HeatingEvaluationRequester>(relaxUnitFun = true),
        aHeaterCommander(devicesRepository)
    )

    init {
        every { timeProvider.currentLocalDateTime() } returns LocalDateTime.of(2026, 12, 7, 12, 0)
    }

    @Test fun `a disable requested while an evaluation commands a heater sends OFF after the evaluation's ON`() {
        // Given
        heatingSettings.givenEnabled(true)
        val heater = givenHeaterInAreaThatRequiresHeating()
        val onInFlight = CountDownLatch(1)
        val releaseOn = CountDownLatch(1)
        heater.beforeOn = {
            onInFlight.countDown()
            releaseOn.await(5, SECONDS)
        }
        val evaluationThread = thread { evaluation.execute() }
        onInFlight.await(5, SECONDS) shouldBe true

        // When
        val disableThread = thread { disable.execute(false) }
        disableThread.join(500)
        releaseOn.countDown()
        evaluationThread.join(5_000)
        disableThread.join(5_000)

        // Then
        withClue("the disable should wait for the evaluation in progress, so the heater ends up OFF") {
            heater.commands shouldBe listOf(HeaterCommandSent.ON, HeaterCommandSent.OFF)
        }
    }

    private fun givenHeaterInAreaThatRequiresHeating(): FakeHeater {
        val sensorDto = aSensor()
        val sensor = sensorDto.toSensorMockk(factory)
        every { sensor.fetchReadings() } returns aThermoHygroDataValue(temperature = Temperature.of("18")).right()
        val heater = FakeHeater()
        val heaterDto = anActuator(uuid = heater.uuid)
        every { factory.createDevice(heaterDto) } returns heater
        devicesRepository.givenDevice(sensorDto, heaterDto)
        val area = anAreaWithDevicesView(sensors = listOf(sensorDto), actuators = listOf(heaterDto))
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(area).right()
        temperatureSettingsRepository.givenSetting(
            anAreaTemperatureSetting(
                areaId = area.uuid,
                defaultTemperature = Temperature.of("21"),
                temperatureSchedule = emptySet()
            )
        )
        return heater
    }
}
