package org.agrfesta.sh.api.core.application.usecases.home

import arrow.core.left
import arrow.core.right
import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.agrfesta.sh.api.core.application.ports.outbounds.TimeProvider
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasWithDevicesRepository
import org.agrfesta.sh.api.core.application.readmodels.commons.FieldFailure
import org.agrfesta.sh.api.core.application.readmodels.commons.FieldSuccess
import org.agrfesta.sh.api.core.application.usecases.heating.EvaluateHeatingStateService.Companion.HEATING_ENABLED_KEY
import org.agrfesta.sh.api.core.application.usecases.heating.HeatingStrategySelector.Companion.HEATING_STRATEGY_KEY
import org.agrfesta.sh.api.core.domain.alerts.AlertLifecycle
import org.agrfesta.sh.api.core.domain.alerts.AlertStatus
import org.agrfesta.sh.api.core.domain.alerts.AlertTarget
import org.agrfesta.sh.api.core.domain.alerts.AlertType
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.commons.average
import org.agrfesta.sh.api.core.domain.devices.Provider
import org.agrfesta.sh.api.core.domain.failures.AreaRepositoryError
import org.agrfesta.sh.api.core.domain.failures.DashboardRepositoryError
import org.agrfesta.sh.api.core.domain.heating.SharedHeatingStrategy
import org.agrfesta.sh.api.domain.aSensor
import org.agrfesta.sh.api.domain.aTemperatureInterval
import org.agrfesta.sh.api.domain.anActuator
import org.agrfesta.sh.api.domain.anAlert
import org.agrfesta.sh.api.domain.anAreaTemperatureSetting
import org.agrfesta.sh.api.domain.anAreaWithDevicesView
import org.agrfesta.sh.api.utils.FakeAlertsRepository
import org.agrfesta.sh.api.utils.FakeAreasRepository
import org.agrfesta.sh.api.utils.FakePropertyRepository
import org.agrfesta.sh.api.utils.FakeSensorsCurrentReadingsRepository
import org.agrfesta.sh.api.utils.FakeTemperatureSettingsRepository
import org.agrfesta.test.mothers.aRandomTemperature
import org.agrfesta.test.mothers.aRandomThermoHygroData
import org.junit.jupiter.api.Test
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.THURSDAY
import java.time.DayOfWeek.TUESDAY
import java.time.DayOfWeek.WEDNESDAY
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.UUID

class GetHomeDashboardServiceTest {
    private val propertyRepository = FakePropertyRepository()
    private val areasWithDevicesRepository: AreasWithDevicesRepository = mockk()
    private val sensorsCurrentReadingsRepository = FakeSensorsCurrentReadingsRepository()

    /** Only [FakeTemperatureSettingsRepository.createSetting] reads it, and the dashboard never creates a setting. */
    private val areasRepository = FakeAreasRepository()
    private val temperatureSettingsRepository = FakeTemperatureSettingsRepository(areasRepository)
    private val timeProvider: TimeProvider = mockk()
    private val alertsRepository = FakeAlertsRepository()

    /** The date of the current moment, where the day of the week is not the subject: the intervals hold every day. */
    private val aDay = LocalDate.of(2026, 12, 7)

    private val sut = GetHomeDashboardService(
        propertyRepository,
        areasWithDevicesRepository,
        sensorsCurrentReadingsRepository,
        temperatureSettingsRepository,
        timeProvider,
        alertsRepository
    )

    init {
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns emptyList<Nothing>().right()
        every { timeProvider.currentLocalDateTime() } returns LocalTime.NOON.atDate(aDay)
    }

    // heatingActive ///////////////////////////////////////////////////////////////////////////////////////////////////

    @Test fun `execute() heatingActive is true when heating_enabled property is true`() {
        propertyRepository.givenProperty(HEATING_ENABLED_KEY, "true")

        val result = sut.execute().shouldBeRight()

        withClue("heatingActive") { result.globalState.heatingActive shouldBe FieldSuccess(true) }
    }

    @Test fun `execute() heatingActive is true when heating_enabled property is TRUE (case insensitive)`() {
        propertyRepository.givenProperty(HEATING_ENABLED_KEY, "TRUE")

        val result = sut.execute().shouldBeRight()

        withClue("heatingActive") { result.globalState.heatingActive shouldBe FieldSuccess(true) }
    }

    @Test fun `execute() heatingActive is false when heating_enabled property is false`() {
        propertyRepository.givenProperty(HEATING_ENABLED_KEY, "false")

        val result = sut.execute().shouldBeRight()

        withClue("heatingActive") { result.globalState.heatingActive shouldBe FieldSuccess(false) }
    }

    @Test fun `execute() heatingActive is false when heating_enabled property is absent`() {
        val result = sut.execute().shouldBeRight()

        withClue("heatingActive") { result.globalState.heatingActive shouldBe FieldSuccess(false) }
    }

    @Test fun `execute() heatingActive is a field failure when heating_enabled lookup fails`() {
        propertyRepository.givenReadFails()

        val result = sut.execute().shouldBeRight()

        withClue("heatingActive") {
            result.globalState.heatingActive shouldBe FieldFailure("Unable to retrieve heating status")
        }
    }

    // strategy ////////////////////////////////////////////////////////////////////////////////////////////////////////

    @Test fun `execute() strategy is ECONOMY when heating_strategy property is ECONOMY`() {
        propertyRepository.givenProperty(HEATING_STRATEGY_KEY, "ECONOMY")

        val result = sut.execute().shouldBeRight()

        withClue("strategy") { result.globalState.strategy shouldBe FieldSuccess(SharedHeatingStrategy.ECONOMY) }
    }

    @Test fun `execute() strategy is COMFORT when heating_strategy property is comfort (case insensitive)`() {
        propertyRepository.givenProperty(HEATING_STRATEGY_KEY, "comfort")

        val result = sut.execute().shouldBeRight()

        withClue("strategy") { result.globalState.strategy shouldBe FieldSuccess(SharedHeatingStrategy.COMFORT) }
    }

    @Test fun `execute() strategy is COMFORT when heating_strategy property has surrounding spaces`() {
        propertyRepository.givenProperty(HEATING_STRATEGY_KEY, "  comfort  ")

        val result = sut.execute().shouldBeRight()

        withClue("strategy should ignore the spaces around the saved name") {
            result.globalState.strategy shouldBe FieldSuccess(SharedHeatingStrategy.COMFORT)
        }
    }

    @Test fun `execute() strategy is null when heating_strategy property is absent`() {
        val result = sut.execute().shouldBeRight()

        withClue("strategy") { result.globalState.strategy shouldBe FieldSuccess(null) }
    }

    @Test fun `execute() strategy is null when heating_strategy property has an unrecognized value`() {
        propertyRepository.givenProperty(HEATING_STRATEGY_KEY, "UNKNOWN")

        val result = sut.execute().shouldBeRight()

        withClue("strategy") { result.globalState.strategy shouldBe FieldSuccess(null) }
    }

    @Test fun `execute() strategy is a field failure when heating_strategy lookup fails`() {
        propertyRepository.givenReadFails()

        val result = sut.execute().shouldBeRight()

        withClue("strategy") {
            result.globalState.strategy shouldBe FieldFailure("Unable to retrieve heating strategy")
        }
    }

    // areas ///////////////////////////////////////////////////////////////////////////////////////////////////////////

    @Test fun `execute() returns Left when areas repository lookup fails`() {
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns AreaRepositoryError.left()

        val result = sut.execute().shouldBeLeft()

        result shouldBe DashboardRepositoryError
    }

    @Test fun `execute() areas is empty when no areas exist`() {
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns emptyList<Nothing>().right()

        val result = sut.execute().shouldBeRight()

        withClue("areas") { result.areas shouldBe emptyList() }
    }

    @Test fun `execute() areas contains id and name for each area`() {
        val area1 = anAreaWithDevicesView()
        val area2 = anAreaWithDevicesView()
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(area1, area2).right()

        val result = sut.execute().shouldBeRight()

        withClue("areas") {
            result.areas.map { it.id to it.name } shouldContainExactlyInAnyOrder listOf(
                area1.uuid to area1.name,
                area2.uuid to area2.name
            )
        }
    }

    // heating — currentTemperature ////////////////////////////////////////////////////////////////////////////////////

    @Test fun `execute() area heating currentTemperature is null when area has no sensors`() {
        val area = anAreaWithDevicesView(sensors = emptyList())
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(area).right()

        val result = sut.execute().shouldBeRight()

        withClue("currentTemperature") {
            result.areas.shouldNotBeEmpty().first()
                .measurements.heating.shouldNotBeNull()
                .currentTemperature shouldBe FieldSuccess(null)
        }
    }

    @Test
    fun `execute() area heating currentTemperature is the sensor temperature when area has one sensor with readings`() {
        val sensor = aSensor()
        val data = aRandomThermoHygroData()
        val area = anAreaWithDevicesView(sensors = listOf(sensor))
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(area).right()
        sensorsCurrentReadingsRepository.givenReadings(sensor, data)

        val result = sut.execute().shouldBeRight()

        withClue("currentTemperature") {
            result.areas.shouldNotBeEmpty().first()
                .measurements.heating.shouldNotBeNull()
                .currentTemperature shouldBe FieldSuccess(data.temperature)
        }
    }

    @Test fun `execute() area heating currentTemperature is null when sensor has no cached readings`() {
        val sensor = aSensor()
        val area = anAreaWithDevicesView(sensors = listOf(sensor))
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(area).right()

        val result = sut.execute().shouldBeRight()

        withClue("currentTemperature") {
            result.areas.shouldNotBeEmpty().first()
                .measurements.heating.shouldNotBeNull()
                .currentTemperature shouldBe FieldSuccess(null)
        }
    }

    @Test
    fun `execute() area heating currentTemperature is the average when area has multiple sensors with readings`() {
        val sensor1 = aSensor()
        val sensor2 = aSensor()
        val data1 = aRandomThermoHygroData()
        val data2 = aRandomThermoHygroData()
        val area = anAreaWithDevicesView(sensors = listOf(sensor1, sensor2))
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(area).right()
        sensorsCurrentReadingsRepository.givenReadings(sensor1, data1)
        sensorsCurrentReadingsRepository.givenReadings(sensor2, data2)

        val result = sut.execute().shouldBeRight()

        withClue("currentTemperature") {
            result.areas.shouldNotBeEmpty().first()
                .measurements.heating.shouldNotBeNull()
                .currentTemperature shouldBe FieldSuccess(listOf(data1.temperature, data2.temperature).average())
        }
    }

    @Test
    fun `execute() area heating currentTemperature is average of readings when some sensors have no cached readings`() {
        val sensor1 = aSensor()
        val sensor2 = aSensor()
        val data = aRandomThermoHygroData()
        val area = anAreaWithDevicesView(sensors = listOf(sensor1, sensor2))
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(area).right()
        sensorsCurrentReadingsRepository.givenReadings(sensor1, data)

        val result = sut.execute().shouldBeRight()

        withClue("currentTemperature") {
            result.areas.shouldNotBeEmpty().first()
                .measurements.heating.shouldNotBeNull()
                .currentTemperature shouldBe FieldSuccess(data.temperature)
        }
    }

    @Test fun `execute() area heating currentTemperature is a FieldFailure when sensor readings lookup fails`() {
        val sensor = aSensor()
        val area = anAreaWithDevicesView(sensors = listOf(sensor))
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(area).right()
        sensorsCurrentReadingsRepository.givenLookupFails(sensor)

        val result = sut.execute().shouldBeRight()

        withClue("currentTemperature") {
            result.areas.shouldNotBeEmpty().first()
                .measurements.heating.shouldNotBeNull()
                .currentTemperature shouldBe FieldFailure("Unable to retrieve area temperature readings")
        }
    }

    @Test fun `execute() area heating currentTemperature ignores a failed sensor when another sensor succeeds`() {
        val failingSensor = aSensor()
        val workingSensor = aSensor()
        val data = aRandomThermoHygroData()
        val area = anAreaWithDevicesView(sensors = listOf(failingSensor, workingSensor))
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(area).right()
        sensorsCurrentReadingsRepository.givenLookupFails(failingSensor)
        sensorsCurrentReadingsRepository.givenReadings(workingSensor, data)

        val result = sut.execute().shouldBeRight()

        withClue("currentTemperature") {
            result.areas.shouldNotBeEmpty().first()
                .measurements.heating.shouldNotBeNull()
                .currentTemperature shouldBe FieldSuccess(data.temperature)
        }
    }

    // heating — targetTemperature /////////////////////////////////////////////////////////////////////////////////////

    @Test fun `execute() area heating targetTemperature is null when no temperature setting exists for the area`() {
        val area = anAreaWithDevicesView()
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(area).right()

        val result = sut.execute().shouldBeRight()

        withClue("targetTemperature") {
            result.areas.shouldNotBeEmpty().first()
                .measurements.heating.shouldNotBeNull()
                .targetTemperature shouldBe FieldSuccess(null)
        }
    }

    @Test
    fun `execute() area heating targetTemperature is the default temperature when no interval matches`() {
        val area = anAreaWithDevicesView()
        val setting = anAreaTemperatureSetting(areaId = area.uuid, temperatureSchedule = emptySet())
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(area).right()
        temperatureSettingsRepository.givenSetting(setting)
        every { timeProvider.currentLocalDateTime() } returns LocalTime.of(12, 0).atDate(aDay)

        val result = sut.execute().shouldBeRight()

        withClue("targetTemperature") {
            result.areas.shouldNotBeEmpty().first()
                .measurements.heating.shouldNotBeNull()
                .targetTemperature shouldBe FieldSuccess(setting.defaultTemperature)
        }
    }

    @Test fun `execute() area heating targetTemperature is the interval temperature when a matching interval exists`() {
        val area = anAreaWithDevicesView()
        val intervalTemp = aRandomTemperature()
        val interval = aTemperatureInterval(
            temperature = intervalTemp,
            startTime = LocalTime.of(13, 0),
            endTime = LocalTime.of(15, 0)
        )
        val setting = anAreaTemperatureSetting(areaId = area.uuid, temperatureSchedule = setOf(interval))
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(area).right()
        temperatureSettingsRepository.givenSetting(setting)
        every { timeProvider.currentLocalDateTime() } returns LocalTime.of(14, 0).atDate(aDay)

        val result = sut.execute().shouldBeRight()

        withClue("targetTemperature") {
            result.areas.shouldNotBeEmpty().first()
                .measurements.heating.shouldNotBeNull()
                .targetTemperature shouldBe FieldSuccess(intervalTemp)
        }
    }

    @Test
    fun `execute() area heating targetTemperature is the default temperature on a day the interval does not declare`() {
        // Given
        val area = anAreaWithDevicesView()
        val workingDaysInterval = aTemperatureInterval(
            temperature = Temperature.of("21.0"),
            startTime = LocalTime.of(7, 0),
            endTime = LocalTime.of(9, 0),
            days = setOf(MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY)
        )
        val setting = anAreaTemperatureSetting(
            areaId = area.uuid,
            defaultTemperature = Temperature.of("19.0"),
            temperatureSchedule = setOf(workingDaysInterval)
        )
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(area).right()
        temperatureSettingsRepository.givenSetting(setting)
        val saturdayAtEight = LocalDateTime.of(2026, 12, 5, 8, 0)
        every { timeProvider.currentLocalDateTime() } returns saturdayAtEight

        // When
        val result = sut.execute().shouldBeRight()

        // Then
        withClue("targetTemperature on saturday 08:00 should be the default, the interval holds monday to friday") {
            result.areas.shouldNotBeEmpty().first()
                .measurements.heating.shouldNotBeNull()
                .targetTemperature shouldBe FieldSuccess(setting.defaultTemperature)
        }
    }

    @Test fun `execute() area heating targetTemperature is a FieldFailure when temperature settings lookup fails`() {
        val area = anAreaWithDevicesView()
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(area).right()
        temperatureSettingsRepository.givenReadFails()

        val result = sut.execute().shouldBeRight()

        withClue("targetTemperature") {
            result.areas.shouldNotBeEmpty().first()
                .measurements.heating.shouldNotBeNull()
                .targetTemperature shouldBe FieldFailure("Unable to retrieve area target temperature")
        }
    }

    @Test fun `execute() area heating targetTemperature is the scheduled target when heating is enabled`() {
        val scheduled = givenAnAreaWithAScheduledTargetAtTheCurrentTime()
        propertyRepository.givenProperty(HEATING_ENABLED_KEY, "true")

        val result = sut.execute().shouldBeRight()

        withClue("targetTemperature should be the scheduled target when heating is enabled") {
            result.areas.shouldNotBeEmpty().first()
                .measurements.heating.shouldNotBeNull()
                .targetTemperature shouldBe FieldSuccess(scheduled)
        }
    }

    @Test fun `execute() area heating targetTemperature is the scheduled target when heating is disabled`() {
        val scheduled = givenAnAreaWithAScheduledTargetAtTheCurrentTime()
        propertyRepository.givenProperty(HEATING_ENABLED_KEY, "false")

        val result = sut.execute().shouldBeRight()

        withClue("targetTemperature should be the scheduled target even when heating is disabled") {
            result.areas.shouldNotBeEmpty().first()
                .measurements.heating.shouldNotBeNull()
                .targetTemperature shouldBe FieldSuccess(scheduled)
        }
    }

    @Test
    fun `execute() area heating targetTemperature is the scheduled target when the heating flag cannot be read`() {
        val scheduled = givenAnAreaWithAScheduledTargetAtTheCurrentTime()
        propertyRepository.givenReadFails()

        val result = sut.execute().shouldBeRight()

        withClue("targetTemperature should be the scheduled target even when the heating flag cannot be read") {
            result.areas.shouldNotBeEmpty().first()
                .measurements.heating.shouldNotBeNull()
                .targetTemperature shouldBe FieldSuccess(scheduled)
        }
    }

    /**
     * One area whose schedule sets 21.0 from 17:00 to 22:00, read at 18:00.
     * Returns the scheduled target.
     */
    private fun givenAnAreaWithAScheduledTargetAtTheCurrentTime(): Temperature {
        val area = anAreaWithDevicesView()
        val scheduled = Temperature.of("21.0")
        val interval = aTemperatureInterval(
            temperature = scheduled,
            startTime = LocalTime.of(17, 0),
            endTime = LocalTime.of(22, 0)
        )
        val setting = anAreaTemperatureSetting(areaId = area.uuid, temperatureSchedule = setOf(interval))
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(area).right()
        temperatureSettingsRepository.givenSetting(setting)
        every { timeProvider.currentLocalDateTime() } returns LocalTime.of(18, 0).atDate(aDay)
        return scheduled
    }

    // humidity — relative /////////////////////////////////////////////////////////////////////////////////////////////

    @Test fun `execute() area humidity relative is null when area has no sensors`() {
        val area = anAreaWithDevicesView(sensors = emptyList())
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(area).right()

        val result = sut.execute().shouldBeRight()

        withClue("relative") {
            result.areas.shouldNotBeEmpty().first()
                .measurements.humidity.shouldNotBeNull()
                .relative shouldBe FieldSuccess(null)
        }
    }

    @Test fun `execute() area humidity relative is the sensor humidity when area has one sensor with readings`() {
        val sensor = aSensor()
        val data = aRandomThermoHygroData()
        val area = anAreaWithDevicesView(sensors = listOf(sensor))
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(area).right()
        sensorsCurrentReadingsRepository.givenReadings(sensor, data)

        val result = sut.execute().shouldBeRight()

        withClue("relative") {
            result.areas.shouldNotBeEmpty().first()
                .measurements.humidity.shouldNotBeNull()
                .relative shouldBe FieldSuccess(data.relativeHumidity.value)
        }
    }

    @Test fun `execute() area humidity relative is null when sensor has no cached readings`() {
        val sensor = aSensor()
        val area = anAreaWithDevicesView(sensors = listOf(sensor))
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(area).right()

        val result = sut.execute().shouldBeRight()

        withClue("relative") {
            result.areas.shouldNotBeEmpty().first()
                .measurements.humidity.shouldNotBeNull()
                .relative shouldBe FieldSuccess(null)
        }
    }

    @Test fun `execute() area humidity relative is the average when area has multiple sensors with readings`() {
        val sensor1 = aSensor()
        val sensor2 = aSensor()
        val data1 = aRandomThermoHygroData()
        val data2 = aRandomThermoHygroData()
        val area = anAreaWithDevicesView(sensors = listOf(sensor1, sensor2))
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(area).right()
        sensorsCurrentReadingsRepository.givenReadings(sensor1, data1)
        sensorsCurrentReadingsRepository.givenReadings(sensor2, data2)

        val result = sut.execute().shouldBeRight()

        withClue("relative") {
            result.areas.shouldNotBeEmpty().first()
                .measurements.humidity.shouldNotBeNull()
                .relative shouldBe FieldSuccess(listOf(data1.relativeHumidity, data2.relativeHumidity).average())
        }
    }

    @Test
    fun `execute() area humidity relative is average of readings when some sensors have no cached readings`() {
        val sensor1 = aSensor()
        val sensor2 = aSensor()
        val data = aRandomThermoHygroData()
        val area = anAreaWithDevicesView(sensors = listOf(sensor1, sensor2))
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(area).right()
        sensorsCurrentReadingsRepository.givenReadings(sensor1, data)

        val result = sut.execute().shouldBeRight()

        withClue("relative") {
            result.areas.shouldNotBeEmpty().first()
                .measurements.humidity.shouldNotBeNull()
                .relative shouldBe FieldSuccess(data.relativeHumidity.value)
        }
    }

    @Test fun `execute() area humidity relative is a FieldFailure when sensor readings lookup fails`() {
        val sensor = aSensor()
        val area = anAreaWithDevicesView(sensors = listOf(sensor))
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(area).right()
        sensorsCurrentReadingsRepository.givenLookupFails(sensor)

        val result = sut.execute().shouldBeRight()

        withClue("relative") {
            result.areas.shouldNotBeEmpty().first()
                .measurements.humidity.shouldNotBeNull()
                .relative shouldBe FieldFailure("Unable to retrieve area humidity readings")
        }
    }

    @Test fun `execute() area humidity relative ignores a failed sensor when another sensor succeeds`() {
        val failingSensor = aSensor()
        val workingSensor = aSensor()
        val data = aRandomThermoHygroData()
        val area = anAreaWithDevicesView(sensors = listOf(failingSensor, workingSensor))
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(area).right()
        sensorsCurrentReadingsRepository.givenLookupFails(failingSensor)
        sensorsCurrentReadingsRepository.givenReadings(workingSensor, data)

        val result = sut.execute().shouldBeRight()

        withClue("relative") {
            result.areas.shouldNotBeEmpty().first()
                .measurements.humidity.shouldNotBeNull()
                .relative shouldBe FieldSuccess(data.relativeHumidity.value)
        }
    }

    // activeAlerts ////////////////////////////////////////////////////////////////////////////////////////////////////

    @Test fun `execute() area activeAlerts is an empty set when there are no open alerts`() {
        val area = anAreaWithDevicesView(sensors = listOf(aSensor()))
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(area).right()

        val result = sut.execute().shouldBeRight()

        withClue("activeAlerts should be empty when no alert is stored") {
            result.areas.shouldNotBeEmpty().first().activeAlerts shouldBe FieldSuccess(emptySet<AlertType>())
        }
    }

    @Test fun `execute() area activeAlerts is an empty set when the only alert of the area's devices is resolved`() {
        val sensor = aSensor()
        val area = anAreaWithDevicesView(sensors = listOf(sensor))
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(area).right()
        alertsRepository.givenAlert(
            anAlert(target = AlertTarget.Device(sensor.uuid), lifecycle = AlertLifecycle.Resolved(Instant.now()))
        )

        val result = sut.execute().shouldBeRight()

        withClue("activeAlerts should ignore a resolved alert on a device of the area") {
            result.areas.shouldNotBeEmpty().first().activeAlerts shouldBe FieldSuccess(emptySet<AlertType>())
        }
    }

    @Test fun `execute() area activeAlerts contains the alert type when an open alert targets a sensor of the area`() {
        val sensor = aSensor()
        val area = anAreaWithDevicesView(sensors = listOf(sensor))
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(area).right()
        alertsRepository.givenAlert(anAlert(type = AlertType.BATTERY_LOW, target = AlertTarget.Device(sensor.uuid)))

        val result = sut.execute().shouldBeRight()

        withClue("activeAlerts") {
            result.areas.shouldNotBeEmpty().first().activeAlerts shouldBe FieldSuccess(setOf(AlertType.BATTERY_LOW))
        }
    }

    @Test fun `execute() area activeAlerts excludes open alerts not targeting a device of the area`() {
        val sensor = aSensor()
        val area = anAreaWithDevicesView(sensors = listOf(sensor))
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(area).right()
        alertsRepository.givenAlert(
            anAlert(target = AlertTarget.Device(UUID.randomUUID())),
            anAlert(target = AlertTarget.Provider(Provider.SWITCHBOT)),
            anAlert(target = AlertTarget.Global)
        )

        val result = sut.execute().shouldBeRight()

        withClue("activeAlerts") {
            result.areas.shouldNotBeEmpty().first().activeAlerts shouldBe FieldSuccess(emptySet<AlertType>())
        }
    }

    @Test
    fun `execute() area activeAlerts contains the alert type when an open alert targets an actuator of the area`() {
        val actuator = anActuator()
        val area = anAreaWithDevicesView(actuators = listOf(actuator))
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(area).right()
        alertsRepository.givenAlert(anAlert(type = AlertType.BATTERY_LOW, target = AlertTarget.Device(actuator.uuid)))

        val result = sut.execute().shouldBeRight()

        withClue("activeAlerts") {
            result.areas.shouldNotBeEmpty().first().activeAlerts shouldBe FieldSuccess(setOf(AlertType.BATTERY_LOW))
        }
    }

    @Test fun `execute() area activeAlerts is a FieldFailure on every area when open alerts lookup fails`() {
        val area1 = anAreaWithDevicesView(sensors = listOf(aSensor()))
        val area2 = anAreaWithDevicesView()
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(area1, area2).right()
        alertsRepository.givenReadFails()

        val result = sut.execute().shouldBeRight()

        withClue("activeAlerts") {
            result.areas.shouldNotBeEmpty().forEach { area ->
                area.activeAlerts shouldBe FieldFailure("Unable to retrieve active alerts")
            }
        }
    }

    @Test fun `execute() reads open alerts once regardless of the number of areas and devices`() {
        val area1 = anAreaWithDevicesView(sensors = listOf(aSensor()))
        val area2 = anAreaWithDevicesView(sensors = listOf(aSensor()), actuators = listOf(anActuator()))
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(area1, area2).right()

        sut.execute().shouldBeRight()

        withClue("the open alerts should be read once for the whole dashboard") {
            alertsRepository.readsOf(AlertStatus.OPEN) shouldBe 1
        }
    }
}
