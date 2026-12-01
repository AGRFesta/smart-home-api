package org.agrfesta.sh.api.core.application.usecases.sensors

import arrow.core.left
import arrow.core.right
import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.agrfesta.sh.api.core.application.ports.inbounds.alerts.EvaluateAlertsUseCase
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.BatteryPowered
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.DeviceDriver
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.FailureByException
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.ProviderDevicesFactory
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.Sensor
import org.agrfesta.sh.api.core.application.ports.outbounds.home.HomeStateRefreshPublisher
import org.agrfesta.sh.api.core.domain.devices.Device
import org.agrfesta.sh.api.core.domain.devices.Provider
import org.agrfesta.sh.api.core.domain.failures.DevicesProviderError
import org.agrfesta.sh.api.core.domain.failures.FetchSensorReadingsError
import org.agrfesta.sh.api.domain.aDevice
import org.agrfesta.sh.api.domain.aSensor
import org.agrfesta.sh.api.domain.anActuator
import org.agrfesta.sh.api.utils.FakeDeviceBatteryRepository
import org.agrfesta.sh.api.utils.FakeDevicesRepository
import org.agrfesta.sh.api.utils.FakeSensorsCurrentReadingsRepository
import org.agrfesta.test.mothers.aThermoHygroDataValue
import org.junit.jupiter.api.Test

class FetchSensorReadingsServiceTest {
    private val devicesRepository = FakeDevicesRepository()
    private val factory: ProviderDevicesFactory = mockk<ProviderDevicesFactory>().also {
        every { it.provider } returns Provider.SWITCHBOT
    }
    private val readingsRepository = FakeSensorsCurrentReadingsRepository()
    private val homeStateRefreshPublisher: HomeStateRefreshPublisher = mockk(relaxUnitFun = true)
    private val deviceBatteryRepository = FakeDeviceBatteryRepository()
    private val evaluateAlertsUseCase: EvaluateAlertsUseCase = mockk(relaxUnitFun = true)

    private val sut = FetchSensorReadingsService(
        devicesRepository,
        listOf(factory),
        readingsRepository,
        homeStateRefreshPublisher,
        deviceBatteryRepository,
        evaluateAlertsUseCase
    )

    /** A driver that is battery-powered without being a [Sensor]. */
    private interface BatteryDriver : DeviceDriver, BatteryPowered

    /** A driver that is both a [Sensor] and battery-powered. */
    private interface SensorBatteryDriver : Sensor, BatteryPowered

    /** A driver mock with the provider identity of [device], as the factory builds it in production. */
    private inline fun <reified T : DeviceDriver> driverOf(device: Device): T = mockk<T>().also {
        every { it.provider } returns device.provider
        every { it.deviceProviderId } returns device.deviceProviderId
    }

    @Test
    fun `execute() returns Left(FetchSensorReadingsError) when getAll() fails`() {
        devicesRepository.givenDevice(aSensor())
        devicesRepository.givenReadFails()

        val result = sut.execute()

        result.shouldBeLeft().shouldBeInstanceOf<FetchSensorReadingsError>()
        withClue("no readings should be stored when the devices cannot be read") {
            readingsRepository.isEmpty() shouldBe true
        }
    }

    @Test
    fun `execute() returns Right(Unit) and stores no readings when device list is empty`() {
        val result = sut.execute()

        result.shouldBeRight()
        withClue("no readings should be stored when there is no device") {
            readingsRepository.isEmpty() shouldBe true
        }
    }

    @Test
    fun `execute() returns Right(Unit) and stores no readings or battery levels when no device is a sensor`() {
        val noFeatureDevice = aDevice()
        val actuator = anActuator()
        devicesRepository.givenDevice(noFeatureDevice, actuator)
        every { factory.createDevice(noFeatureDevice) } returns mockk<DeviceDriver>()
        every { factory.createDevice(actuator) } returns mockk<DeviceDriver>()

        val result = sut.execute()

        result.shouldBeRight()
        withClue("no readings should be stored for a driver that is not a sensor") {
            readingsRepository.storedReadings(noFeatureDevice).shouldBeNull()
            readingsRepository.storedReadings(actuator).shouldBeNull()
        }
        withClue("no battery level should be stored for a driver that is not battery-powered") {
            deviceBatteryRepository.storedBatteryLevel(noFeatureDevice).shouldBeNull()
            deviceBatteryRepository.storedBatteryLevel(actuator).shouldBeNull()
        }
    }

    @Test fun `execute() stores no readings when sensor fetchReadings() fails`() {
        val deviceRecord = aSensor()
        val sensorDriver = driverOf<Sensor>(deviceRecord)
        devicesRepository.givenDevice(deviceRecord)
        every { factory.createDevice(deviceRecord) } returns sensorDriver
        every { sensorDriver.fetchReadings() } returns FailureByException(RuntimeException("provider error")).left()

        val result = sut.execute()

        result.shouldBeRight()
        withClue("no readings should be stored when the sensor fails to return them") {
            readingsRepository.storedReadings(deviceRecord).shouldBeNull()
        }
    }

    @Test fun `execute() continues processing remaining sensors when one fetchReadings() fails`() {
        val failingRecord = aSensor()
        val successRecord = aSensor()
        val failingDriver = driverOf<Sensor>(failingRecord)
        val successDriver = driverOf<Sensor>(successRecord)
        val thermoHygro = aThermoHygroDataValue()
        devicesRepository.givenDevice(failingRecord, successRecord)
        every { factory.createDevice(failingRecord) } returns failingDriver
        every { factory.createDevice(successRecord) } returns successDriver
        every { failingDriver.fetchReadings() } returns FailureByException(RuntimeException("provider error")).left()
        every { successDriver.fetchReadings() } returns thermoHygro.right()

        val result = sut.execute()

        result.shouldBeRight()
        withClue("the readings of the working sensor should be stored") {
            readingsRepository.storedReadings(successRecord) shouldBe thermoHygro.thermoHygroData
        }
        withClue("no readings should be stored for the failing sensor") {
            readingsRepository.storedReadings(failingRecord).shouldBeNull()
        }
    }

    @Test fun `execute() saves only thermo-hygro results among mixed device and sensor outcomes`() {
        val thermoHygroRecord = aSensor()
        val failingRecord = aSensor()
        val noFeatureRecord = aDevice()
        val thermoHygroDriver = driverOf<Sensor>(thermoHygroRecord)
        val failingDriver = driverOf<Sensor>(failingRecord)
        val thermoHygro = aThermoHygroDataValue()
        devicesRepository.givenDevice(thermoHygroRecord, failingRecord, noFeatureRecord)
        every { factory.createDevice(thermoHygroRecord) } returns thermoHygroDriver
        every { factory.createDevice(failingRecord) } returns failingDriver
        every { factory.createDevice(noFeatureRecord) } returns mockk<DeviceDriver>()
        every { thermoHygroDriver.fetchReadings() } returns thermoHygro.right()
        every { failingDriver.fetchReadings() } returns FailureByException(RuntimeException()).left()

        val result = sut.execute()

        result.shouldBeRight()
        withClue("the readings of the thermo-hygro sensor should be stored") {
            readingsRepository.storedReadings(thermoHygroRecord) shouldBe thermoHygro.thermoHygroData
        }
        withClue("no readings should be stored for the failing sensor and for the device that is not a sensor") {
            readingsRepository.storedReadings(failingRecord).shouldBeNull()
            readingsRepository.storedReadings(noFeatureRecord).shouldBeNull()
        }
    }

    @Test fun `execute() continues processing when save() fails for one sensor`() {
        val failingSaveRecord = aSensor()
        val successRecord = aSensor()
        val failingSaveDriver = driverOf<Sensor>(failingSaveRecord)
        val successDriver = driverOf<Sensor>(successRecord)
        val thermoHygro1 = aThermoHygroDataValue()
        val thermoHygro2 = aThermoHygroDataValue()
        devicesRepository.givenDevice(failingSaveRecord, successRecord)
        every { factory.createDevice(failingSaveRecord) } returns failingSaveDriver
        every { factory.createDevice(successRecord) } returns successDriver
        every { failingSaveDriver.fetchReadings() } returns thermoHygro1.right()
        every { successDriver.fetchReadings() } returns thermoHygro2.right()
        readingsRepository.givenSaveFails(failingSaveRecord)

        val result = sut.execute()

        result.shouldBeRight()
        withClue("the readings of the failing sensor should be saved once, and the save should fail") {
            readingsRepository.saveAttempts(failingSaveRecord) shouldBe 1
            readingsRepository.storedReadings(failingSaveRecord).shouldBeNull()
        }
        withClue("the readings of the sensor after the failed save should be stored") {
            readingsRepository.storedReadings(successRecord) shouldBe thermoHygro2.thermoHygroData
        }
    }

    @Test fun `execute() publishes home state refresh after a successful fetch cycle`() {
        sut.execute()

        verify { homeStateRefreshPublisher.publish() }
    }

    @Test fun `execute() does not publish home state refresh when the fetch cycle fails`() {
        devicesRepository.givenReadFails()

        sut.execute()

        verify(exactly = 0) { homeStateRefreshPublisher.publish() }
    }

    /**
     * Regression guard (#193): a failed polling cycle must trigger no alert evaluation — evaluating on
     * stale data could open or resolve alerts on conditions that no longer hold.
     */
    @Test fun `execute() does not evaluate alerts when the fetch cycle fails`() {
        devicesRepository.givenReadFails()

        sut.execute()

        verify(exactly = 0) { evaluateAlertsUseCase.execute(any()) }
    }

    @Test fun `execute() evaluates alerts on the fetched devices before publishing the home state refresh`() {
        // Given a device without a registered factory: irrelevant to readings, still part of the cycle
        val device = aDevice(provider = Provider.NETATMO)
        devicesRepository.givenDevice(device)

        // When
        sut.execute()

        // Then: the SSE snapshot pushed by this cycle must already reflect the alert transitions
        verifyOrder {
            evaluateAlertsUseCase.execute(listOf(device))
            homeStateRefreshPublisher.publish()
        }
    }

    @Test fun `execute() saves the battery level for a BatteryPowered device`() {
        val deviceRecord = aSensor()
        val driver = driverOf<BatteryDriver>(deviceRecord)
        devicesRepository.givenDevice(deviceRecord)
        every { factory.createDevice(deviceRecord) } returns driver
        every { driver.batteryLevel() } returns 88.right()

        val result = sut.execute()

        result.shouldBeRight()
        withClue("the battery level of the device should be stored") {
            deviceBatteryRepository.storedBatteryLevel(deviceRecord) shouldBe 88
        }
    }

    @Test fun `execute() does not save battery for a device whose driver is not BatteryPowered`() {
        val deviceRecord = aSensor()
        val sensorDriver = driverOf<Sensor>(deviceRecord)
        val thermoHygro = aThermoHygroDataValue()
        devicesRepository.givenDevice(deviceRecord)
        every { factory.createDevice(deviceRecord) } returns sensorDriver
        every { sensorDriver.fetchReadings() } returns thermoHygro.right()

        val result = sut.execute()

        result.shouldBeRight()
        withClue("no battery level should be stored for a driver that is not battery-powered") {
            deviceBatteryRepository.storedBatteryLevel(deviceRecord).shouldBeNull()
        }
    }

    @Test fun `execute() collects battery for a non-sensor BatteryPowered device`() {
        val actuatorRecord = anActuator()
        val driver = driverOf<BatteryDriver>(actuatorRecord)
        devicesRepository.givenDevice(actuatorRecord)
        every { factory.createDevice(actuatorRecord) } returns driver
        every { driver.batteryLevel() } returns 73.right()

        val result = sut.execute()

        result.shouldBeRight()
        withClue("the battery level of the actuator should be stored") {
            deviceBatteryRepository.storedBatteryLevel(actuatorRecord) shouldBe 73
        }
    }

    @Test fun `execute() continues processing remaining devices when batteryLevel() fails for one`() {
        val failingRecord = aSensor()
        val successRecord = anActuator()
        val failingDriver = driverOf<BatteryDriver>(failingRecord)
        val successDriver = driverOf<BatteryDriver>(successRecord)
        devicesRepository.givenDevice(failingRecord, successRecord)
        every { factory.createDevice(failingRecord) } returns failingDriver
        every { factory.createDevice(successRecord) } returns successDriver
        every { failingDriver.batteryLevel() } returns DevicesProviderError(RuntimeException("provider error")).left()
        every { successDriver.batteryLevel() } returns 60.right()

        val result = sut.execute()

        result.shouldBeRight()
        withClue("the battery level of the working device should be stored") {
            deviceBatteryRepository.storedBatteryLevel(successRecord) shouldBe 60
        }
        withClue("no battery level should be stored for the failing device") {
            deviceBatteryRepository.storedBatteryLevel(failingRecord).shouldBeNull()
        }
    }

    @Test fun `execute() continues processing when battery save() fails for one device`() {
        val failingSaveRecord = aSensor()
        val successRecord = anActuator()
        val failingSaveDriver = driverOf<BatteryDriver>(failingSaveRecord)
        val successDriver = driverOf<BatteryDriver>(successRecord)
        devicesRepository.givenDevice(failingSaveRecord, successRecord)
        every { factory.createDevice(failingSaveRecord) } returns failingSaveDriver
        every { factory.createDevice(successRecord) } returns successDriver
        every { failingSaveDriver.batteryLevel() } returns 20.right()
        every { successDriver.batteryLevel() } returns 60.right()
        deviceBatteryRepository.givenSaveFails(failingSaveRecord)

        val result = sut.execute()

        result.shouldBeRight()
        withClue("the battery level of the failing device should be saved once, and the save should fail") {
            deviceBatteryRepository.saveAttempts(failingSaveRecord) shouldBe 1
            deviceBatteryRepository.storedBatteryLevel(failingSaveRecord).shouldBeNull()
        }
        withClue("the battery level of the device after the failed save should be stored") {
            deviceBatteryRepository.storedBatteryLevel(successRecord) shouldBe 60
        }
    }

    @Test fun `execute() collects battery even when the same driver's fetchReadings() fails`() {
        val deviceRecord = aSensor()
        val driver = driverOf<SensorBatteryDriver>(deviceRecord)
        devicesRepository.givenDevice(deviceRecord)
        every { factory.createDevice(deviceRecord) } returns driver
        every { driver.fetchReadings() } returns FailureByException(RuntimeException("provider error")).left()
        every { driver.batteryLevel() } returns 42.right()

        val result = sut.execute()

        result.shouldBeRight()
        withClue("the battery level should be stored although the readings failed") {
            deviceBatteryRepository.storedBatteryLevel(deviceRecord) shouldBe 42
        }
        withClue("no readings should be stored when the sensor fails to return them") {
            readingsRepository.storedReadings(deviceRecord).shouldBeNull()
        }
    }

    @Test fun `execute() reads from a Sensor driver even when the device record has no SENSOR feature`() {
        val deviceRecord = aDevice()
        val sensorDriver = driverOf<Sensor>(deviceRecord)
        val thermoHygro = aThermoHygroDataValue()
        devicesRepository.givenDevice(deviceRecord)
        every { factory.createDevice(deviceRecord) } returns sensorDriver
        every { sensorDriver.fetchReadings() } returns thermoHygro.right()

        val result = sut.execute()

        result.shouldBeRight()
        withClue("the readings of the sensor driver should be stored") {
            readingsRepository.storedReadings(deviceRecord) shouldBe thermoHygro.thermoHygroData
        }
    }

    @Test fun `execute() stores the thermo-hygro data when sensor returns ThermoHygroDataValue`() {
        val deviceRecord = aSensor()
        val sensorDriver = driverOf<Sensor>(deviceRecord)
        val thermoHygro = aThermoHygroDataValue()
        devicesRepository.givenDevice(deviceRecord)
        every { factory.createDevice(deviceRecord) } returns sensorDriver
        every { sensorDriver.fetchReadings() } returns thermoHygro.right()

        val result = sut.execute()

        result.shouldBeRight()
        withClue("the thermo-hygro data returned by the sensor should be stored") {
            readingsRepository.storedReadings(deviceRecord) shouldBe thermoHygro.thermoHygroData
        }
    }
}
