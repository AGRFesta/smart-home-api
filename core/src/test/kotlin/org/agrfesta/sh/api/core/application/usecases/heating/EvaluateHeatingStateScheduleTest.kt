package org.agrfesta.sh.api.core.application.usecases.heating

import arrow.core.left
import arrow.core.right
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.agrfesta.sh.api.core.application.ports.outbounds.TimeProvider
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasWithDevicesRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.FailureByException
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.ProviderDevicesFactory
import org.agrfesta.sh.api.core.application.usecases.heating.EvaluateHeatingStateService.Companion.HEATING_ENABLED_KEY
import org.agrfesta.sh.api.core.domain.areas.AreaTemperatureSetting
import org.agrfesta.sh.api.core.domain.areas.TemperatureInterval
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.devices.ActuatorStatus
import org.agrfesta.sh.api.core.domain.devices.Provider
import org.agrfesta.sh.api.core.domain.heating.HeatableAreaSnapshot
import org.agrfesta.sh.api.core.domain.heating.HeaterCommand
import org.agrfesta.sh.api.core.domain.heating.HeatingDecider
import org.agrfesta.sh.api.domain.aSensor
import org.agrfesta.sh.api.domain.anActuator
import org.agrfesta.sh.api.domain.anAreaWithDevicesView
import org.agrfesta.sh.api.utils.FakeAreasRepository
import org.agrfesta.sh.api.utils.FakeDevicesRepository
import org.agrfesta.sh.api.utils.FakePropertyRepository
import org.agrfesta.sh.api.utils.FakeTemperatureSettingsRepository
import org.junit.jupiter.api.Test
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.THURSDAY
import java.time.DayOfWeek.TUESDAY
import java.time.DayOfWeek.WEDNESDAY
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.UUID

/**
 * How the heating evaluation reads the schedule of an area: the target of the snapshot is the one of
 * the current day of the week and time.
 */
class EvaluateHeatingStateScheduleTest {

    private val devicesRepository = FakeDevicesRepository()
    private val factory: ProviderDevicesFactory = mockk {
        every { provider } returns Provider.SWITCHBOT
    }
    private val areasWithDevicesRepository: AreasWithDevicesRepository = mockk()
    private val temperatureSettingsRepository = FakeTemperatureSettingsRepository(FakeAreasRepository())
    private val propertyRepository = FakePropertyRepository()
    private val timeProvider: TimeProvider = mockk()
    private val decide: HeatingDecider = mockk()
    private val strategySelector: HeatingStrategySelector = mockk {
        every { select() } returns decide
    }

    private val sut = EvaluateHeatingStateService(
        RegisteredDeviceDrivers(devicesRepository, listOf(factory)),
        areasWithDevicesRepository,
        temperatureSettingsRepository,
        strategySelector,
        propertyRepository,
        timeProvider,
        HeatingActuationLock()
    )

    init {
        propertyRepository.givenProperty(HEATING_ENABLED_KEY, "true")
    }

    @Test
    fun `execute() takes as snapshot target the default temperature on a day the interval does not declare`() {
        // Given
        val areaId = givenAHeatableArea()
        val defaultTemperature = Temperature.of("19")
        val workingDaysInterval = TemperatureInterval(
            temperature = Temperature.of("21"),
            startTime = LocalTime.of(7, 0),
            endTime = LocalTime.of(9, 0),
            days = setOf(MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY)
        )
        temperatureSettingsRepository.givenSetting(
            AreaTemperatureSetting(areaId, defaultTemperature, setOf(workingDaysInterval))
        )
        every { timeProvider.currentLocalDateTime() } returns LocalDateTime.of(2026, 12, 5, 8, 0)
        val snapshots = slot<Collection<HeatableAreaSnapshot>>()
        every { decide(capture(snapshots)) } returns HeaterCommand.NONE

        // When
        sut.execute()

        // Then
        withClue("the target on saturday 08:00 should be the default, the interval holds monday to friday") {
            snapshots.captured.single().targetTemperature shouldBe defaultTemperature
        }
    }

    /** One area with a sensor whose reading is unavailable and an OFF heater; returns the area id. */
    private fun givenAHeatableArea(): UUID {
        val sensorDto = aSensor()
        val sensor = sensorDto.toSensorMockk(factory)
        every { sensor.fetchReadings() } returns FailureByException(RuntimeException("unavailable")).left()
        val heaterDto = anActuator()
        val heater = heaterDto.toSharedHeaterMockk(factory)
        every { heater.getActuatorStatus() } returns ActuatorStatus.OFF.right()
        val areaDto = anAreaWithDevicesView(sensors = listOf(sensorDto), actuators = listOf(heaterDto))
        devicesRepository.givenDevice(sensorDto, heaterDto)
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(areaDto).right()
        return areaDto.uuid
    }
}
