package org.agrfesta.sh.api.core.application.usecases.sensors

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.every
import io.mockk.mockk
import org.agrfesta.sh.api.core.application.devices.DeviceModelCatalog
import org.agrfesta.sh.api.core.application.ports.outbounds.TimeProvider
import org.agrfesta.sh.api.core.domain.commons.ThermoHygroData
import org.agrfesta.sh.api.core.domain.devices.DeviceFeature.SENSOR
import org.agrfesta.sh.api.core.domain.devices.DeviceModel
import org.agrfesta.sh.api.core.domain.devices.SensorDataType.HUMIDITY
import org.agrfesta.sh.api.core.domain.devices.SensorDataType.TEMPERATURE
import org.agrfesta.sh.api.core.domain.devices.SensorHistoryData
import org.agrfesta.sh.api.core.domain.failures.SnapshotSensorHistoryError
import org.agrfesta.sh.api.domain.aDevice
import org.agrfesta.sh.api.domain.aDevicePrototype
import org.agrfesta.sh.api.domain.anActuator
import org.agrfesta.sh.api.utils.FakeDevicesRepository
import org.agrfesta.sh.api.utils.FakeSensorsCurrentReadingsRepository
import org.agrfesta.sh.api.utils.FakeSensorsHistoryDataRepository
import org.agrfesta.test.mothers.aRandomThermoHygroData
import org.agrfesta.test.mothers.nowNoMills
import org.junit.jupiter.api.Test
import java.time.Instant

class SnapshotSensorHistoryServiceTest {
    private val devicesRepository = FakeDevicesRepository()
    private val readingsRepository = FakeSensorsCurrentReadingsRepository()
    private val historyRepository = FakeSensorsHistoryDataRepository(devicesRepository)
    private val timeProvider: TimeProvider = mockk()

    private val sensorModel = DeviceModel("test/sensor")
    private val catalog = DeviceModelCatalog(listOf(aDevicePrototype(model = sensorModel, roles = setOf(SENSOR))))

    private val sut =
        SnapshotSensorHistoryService(devicesRepository, readingsRepository, historyRepository, timeProvider, catalog)

    /** A device whose persisted model resolves, via the catalog, to the SENSOR role. */
    private fun aSensorDevice() = aDevice(model = sensorModel)

    /** The two history rows that a snapshot of [readings] at [time] stores. */
    private fun historyOf(readings: ThermoHygroData, time: Instant) = listOf(
        SensorHistoryData(time = time, type = TEMPERATURE, value = readings.temperature.value),
        SensorHistoryData(time = time, type = HUMIDITY, value = readings.relativeHumidity.value)
    )

    @Test fun `execute() returns Left(SnapshotSensorHistoryError) when device repository getAll() fails`() {
        // Given
        val sensor = aSensorDevice()
        devicesRepository.givenDevice(sensor)
        readingsRepository.givenReadings(sensor, aRandomThermoHygroData())
        every { timeProvider.now() } returns nowNoMills()
        devicesRepository.givenReadFails()

        // When
        val result = sut.execute()

        // Then
        result.shouldBeLeft().shouldBeInstanceOf<SnapshotSensorHistoryError>()
        withClue("no history should be stored when the devices cannot be read") {
            historyRepository.storedHistory(sensor.uuid).shouldBeEmpty()
        }
    }

    @Test
    fun `execute() returns Right(Unit) and stores no history when device list is empty`() {
        // When
        val result = sut.execute()

        // Then
        result.shouldBeRight()
        withClue("no history should be stored when there is no device") {
            historyRepository.isEmpty() shouldBe true
        }
    }

    @Test
    fun `execute() returns Right(Unit) and stores no history when no sensor is present`() {
        // Given
        val device = aDevice()
        val actuator = anActuator()
        devicesRepository.givenDevice(device, actuator)
        readingsRepository.givenReadings(device, aRandomThermoHygroData())
        readingsRepository.givenReadings(actuator, aRandomThermoHygroData())
        every { timeProvider.now() } returns nowNoMills()

        // When
        val result = sut.execute()

        // Then
        result.shouldBeRight()
        withClue("no history should be stored for a device that is not a sensor") {
            historyRepository.storedHistory(device.uuid).shouldBeEmpty()
            historyRepository.storedHistory(actuator.uuid).shouldBeEmpty()
        }
    }

    @Test
    fun `execute() stores no history for a sensor when readings lookup returns null`() {
        // Given
        val sensor = aSensorDevice()
        devicesRepository.givenDevice(sensor)
        every { timeProvider.now() } returns nowNoMills()

        // When
        val result = sut.execute()

        // Then
        result.shouldBeRight()
        withClue("no history should be stored for a sensor without readings") {
            historyRepository.storedHistory(sensor.uuid).shouldBeEmpty()
        }
    }

    @Test
    fun `execute() stores no history for a sensor when readings lookup fails`() {
        // Given
        val sensor = aSensorDevice()
        devicesRepository.givenDevice(sensor)
        readingsRepository.givenLookupFails(sensor)
        every { timeProvider.now() } returns nowNoMills()

        // When
        val result = sut.execute()

        // Then
        result.shouldBeRight()
        withClue("no history should be stored for a sensor whose readings cannot be read") {
            historyRepository.storedHistory(sensor.uuid).shouldBeEmpty()
        }
    }

    @Test
    fun `execute() returns Right(Unit) and persists temperature and humidity when a sensor has readings available`() {
        // Given
        val sensor = aSensorDevice()
        val readings = aRandomThermoHygroData()
        val now = nowNoMills()
        devicesRepository.givenDevice(sensor)
        readingsRepository.givenReadings(sensor, readings)
        every { timeProvider.now() } returns now

        // When
        val result = sut.execute()

        // Then
        result.shouldBeRight()
        withClue("the history should hold the temperature and the humidity of the sensor at the current instant") {
            historyRepository.storedHistory(sensor.uuid) shouldContainExactlyInAnyOrder historyOf(readings, now)
        }
    }

    @Test fun `execute() returns Right(Unit) and persists data independently for each sensor`() {
        // Given
        val sensor1 = aSensorDevice()
        val sensor2 = aSensorDevice()
        val readings1 = aRandomThermoHygroData()
        val readings2 = aRandomThermoHygroData()
        val now = nowNoMills()
        devicesRepository.givenDevice(sensor1, sensor2)
        readingsRepository.givenReadings(sensor1, readings1)
        readingsRepository.givenReadings(sensor2, readings2)
        every { timeProvider.now() } returns now

        // When
        val result = sut.execute()

        // Then
        result.shouldBeRight()
        withClue("the history of the first sensor should hold its own readings") {
            historyRepository.storedHistory(sensor1.uuid) shouldContainExactlyInAnyOrder historyOf(readings1, now)
        }
        withClue("the history of the second sensor should hold its own readings") {
            historyRepository.storedHistory(sensor2.uuid) shouldContainExactlyInAnyOrder historyOf(readings2, now)
        }
    }

    @Test fun `execute() continues processing remaining sensors when one has no cached readings`() {
        // Given
        val missingSensor = aSensorDevice()
        val successSensor = aSensorDevice()
        val readings = aRandomThermoHygroData()
        val now = nowNoMills()
        devicesRepository.givenDevice(missingSensor, successSensor)
        readingsRepository.givenReadings(successSensor, readings)
        every { timeProvider.now() } returns now

        // When
        val result = sut.execute()

        // Then
        result.shouldBeRight()
        withClue("no history should be stored for the sensor without readings") {
            historyRepository.storedHistory(missingSensor.uuid).shouldBeEmpty()
        }
        withClue("the history of the sensor with readings should hold them") {
            historyRepository.storedHistory(successSensor.uuid) shouldContainExactlyInAnyOrder
                historyOf(readings, now)
        }
    }

    @Test fun `execute() stores no history for non-sensor devices`() {
        // Given
        val sensor = aSensorDevice()
        val nonSensor = aDevice()
        val readings = aRandomThermoHygroData()
        val now = nowNoMills()
        devicesRepository.givenDevice(sensor, nonSensor)
        readingsRepository.givenReadings(sensor, readings)
        readingsRepository.givenReadings(nonSensor, aRandomThermoHygroData())
        every { timeProvider.now() } returns now

        // When
        val result = sut.execute()

        // Then
        result.shouldBeRight()
        withClue("no history should be stored for the device that is not a sensor") {
            historyRepository.storedHistory(nonSensor.uuid).shouldBeEmpty()
        }
        withClue("the history of the sensor should hold its readings") {
            historyRepository.storedHistory(sensor.uuid) shouldContainExactlyInAnyOrder historyOf(readings, now)
        }
    }

    @Test fun `execute() continues processing when persistTemperature fails for a sensor`() {
        // Given
        val sensor = aSensorDevice()
        val readings = aRandomThermoHygroData()
        val now = nowNoMills()
        devicesRepository.givenDevice(sensor)
        readingsRepository.givenReadings(sensor, readings)
        every { timeProvider.now() } returns now
        historyRepository.givenPersistFails(TEMPERATURE)

        // When
        val result = sut.execute()

        // Then
        result.shouldBeRight()
        withClue("the humidity should be stored although the temperature failed") {
            historyRepository.storedHistory(sensor.uuid) shouldContainExactlyInAnyOrder listOf(
                SensorHistoryData(time = now, type = HUMIDITY, value = readings.relativeHumidity.value)
            )
        }
    }

    @Test fun `execute() continues processing when persistHumidity fails for a sensor`() {
        // Given
        val sensor = aSensorDevice()
        val readings = aRandomThermoHygroData()
        val now = nowNoMills()
        devicesRepository.givenDevice(sensor)
        readingsRepository.givenReadings(sensor, readings)
        every { timeProvider.now() } returns now
        historyRepository.givenPersistFails(HUMIDITY)

        // When
        val result = sut.execute()

        // Then
        result.shouldBeRight()
        withClue("the temperature should be stored although the humidity failed") {
            historyRepository.storedHistory(sensor.uuid) shouldContainExactlyInAnyOrder listOf(
                SensorHistoryData(time = now, type = TEMPERATURE, value = readings.temperature.value)
            )
        }
    }
}
