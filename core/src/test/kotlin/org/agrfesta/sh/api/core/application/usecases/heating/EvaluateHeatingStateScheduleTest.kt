package org.agrfesta.sh.api.core.application.usecases.heating

import arrow.core.right
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.agrfesta.sh.api.core.application.ports.outbounds.TimeProvider
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasWithDevicesRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.ProviderDevicesFactory
import org.agrfesta.sh.api.core.domain.areas.AreaTemperatureSetting
import org.agrfesta.sh.api.core.domain.areas.TemperatureInterval
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.devices.ActuatorStatus
import org.agrfesta.sh.api.core.domain.devices.Provider
import org.agrfesta.sh.api.domain.aHeatingProfile
import org.agrfesta.sh.api.domain.aSensor
import org.agrfesta.sh.api.domain.anActuator
import org.agrfesta.sh.api.domain.anAreaWithDevicesView
import org.agrfesta.sh.api.utils.FakeAreaHeatingProfilesRepository
import org.agrfesta.sh.api.utils.FakeAreasRepository
import org.agrfesta.sh.api.utils.FakeDevicesRepository
import org.agrfesta.sh.api.utils.FakeHeatingProfilesRepository
import org.agrfesta.sh.api.utils.FakeHeatingSettingsRepository
import org.agrfesta.sh.api.utils.FakeTemperatureSettingsRepository
import org.agrfesta.test.mothers.aThermoHygroDataValue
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
 * How the heating evaluation reads the schedule of an area: the target of the decision is the one of
 * the current day of the week and time.
 */
class EvaluateHeatingStateScheduleTest {

    private val devicesRepository = FakeDevicesRepository()
    private val factory: ProviderDevicesFactory = mockk {
        every { provider } returns Provider.SWITCHBOT
    }
    private val areasWithDevicesRepository: AreasWithDevicesRepository = mockk()
    private val areasRepository = FakeAreasRepository()
    private val temperatureSettingsRepository = FakeTemperatureSettingsRepository(areasRepository)
    private val heatingProfilesRepository = FakeHeatingProfilesRepository()
    private val areaHeatingProfilesRepository =
        FakeAreaHeatingProfilesRepository(areasRepository, heatingProfilesRepository)
    private val heatingSettings = FakeHeatingSettingsRepository()
    private val timeProvider: TimeProvider = mockk()
    private val heater = FakeHeater(status = ActuatorStatus.OFF)

    private val sut = EvaluateHeatingStateService(
        RegisteredDeviceDrivers(devicesRepository, listOf(factory)),
        areasWithDevicesRepository,
        AreaHeatingScheduleFinder(areaHeatingProfilesRepository, temperatureSettingsRepository),
        heatingSettings,
        timeProvider,
        HeatingActuationLock(),
        aHeaterCommander(devicesRepository)
    )

    init {
        heatingSettings.givenEnabled(true)
    }

    @Test
    fun `execute() takes as target the default temperature on a day the interval does not declare`() {
        // Given
        val areaId = givenAHeatableArea(current = Temperature.of("19"))
        val workingDaysInterval = TemperatureInterval(
            temperature = Temperature.of("17"),
            startTime = LocalTime.of(7, 0),
            endTime = LocalTime.of(9, 0),
            days = setOf(MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY)
        )
        temperatureSettingsRepository.givenSetting(
            AreaTemperatureSetting(areaId, Temperature.of("21"), setOf(workingDaysInterval))
        )
        every { timeProvider.currentLocalDateTime() } returns LocalDateTime.of(2026, 12, 5, 8, 0)

        // When
        sut.execute()

        // Then
        withClue("the target on saturday 08:00 should be the default of 21, above the 19 of the area: heater ON") {
            heater.commands shouldBe listOf(HeaterCommandSent.ON)
        }
    }

    @Test
    fun `execute() takes as target the one of the followed profile`() {
        // Given
        val areaId = givenAHeatableArea(current = Temperature.of("19.5"))
        val work = aHeatingProfile(
            name = "Lavoro",
            defaultTemperature = Temperature.of("18"),
            intervals = setOf(
                TemperatureInterval(
                    temperature = Temperature.of("21"),
                    startTime = LocalTime.of(7, 0),
                    endTime = LocalTime.of(9, 0),
                    days = setOf(MONDAY)
                )
            )
        )
        heatingProfilesRepository.givenProfile(work)
        areaHeatingProfilesRepository.givenFollows(areaId, work.uuid)
        val mondayAtEight = LocalDateTime.of(2026, 12, 7, 8, 0)
        val mondayAtTen = LocalDateTime.of(2026, 12, 7, 10, 0)
        every { timeProvider.currentLocalDateTime() } returnsMany listOf(mondayAtEight, mondayAtTen)

        // When
        sut.execute()
        sut.execute()

        // Then
        withClue("at 19.5 the heater should be ON at 08:00 for the target of 21, OFF at 10:00 for the one of 18") {
            heater.commands shouldBe listOf(HeaterCommandSent.ON, HeaterCommandSent.OFF)
        }
    }

    /** One area at [current] degrees, served by [heater]; returns the area id. */
    private fun givenAHeatableArea(current: Temperature): UUID {
        val sensorDto = aSensor()
        val sensor = sensorDto.toSensorMockk(factory)
        every { sensor.fetchReadings() } returns aThermoHygroDataValue(temperature = current).right()
        val heaterDto = anActuator(uuid = heater.uuid)
        every { factory.createDevice(heaterDto) } returns heater
        val areaDto = anAreaWithDevicesView(sensors = listOf(sensorDto), actuators = listOf(heaterDto))
        devicesRepository.givenDevice(sensorDto, heaterDto)
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(areaDto).right()
        return areaDto.uuid
    }
}
