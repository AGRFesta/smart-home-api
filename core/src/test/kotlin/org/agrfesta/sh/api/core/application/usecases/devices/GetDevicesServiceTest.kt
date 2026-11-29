package org.agrfesta.sh.api.core.application.usecases.devices

import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContainExactly
import org.agrfesta.sh.api.core.application.devices.DeviceModelCatalog
import org.agrfesta.sh.api.core.domain.devices.DeviceFeature.ACTUATOR
import org.agrfesta.sh.api.core.domain.devices.DeviceFeature.SENSOR
import org.agrfesta.sh.api.core.domain.devices.DeviceModel
import org.agrfesta.sh.api.core.domain.devices.DeviceStatus
import org.agrfesta.sh.api.core.domain.devices.Provider
import org.agrfesta.sh.api.domain.aDevice
import org.agrfesta.sh.api.domain.aDevicePrototype
import org.agrfesta.sh.api.utils.FakeDevicesRepository
import org.junit.jupiter.api.Test

class GetDevicesServiceTest {
    private val devicesRepository = FakeDevicesRepository()

    private val sensorModel = DeviceModel("test/sensor")
    private val actuatorModel = DeviceModel("test/actuator")
    private val catalog = DeviceModelCatalog(
        listOf(
            aDevicePrototype(model = sensorModel, roles = setOf(SENSOR)),
            aDevicePrototype(model = actuatorModel, roles = setOf(ACTUATOR))
        )
    )

    private val sut = GetDevicesService(devicesRepository, catalog)

    @Test
    fun `execute() with a feature filter keeps only devices whose model has that role`() {
        // Given
        val provider = Provider.SWITCHBOT
        val status = DeviceStatus.PAIRED
        val sensor = aDevice(name = "sensor-device", provider = provider, status = status, model = sensorModel)
        val actuator = aDevice(name = "actuator-device", provider = provider, status = status, model = actuatorModel)
        // The repository returns a non-matching device too: filtering by derived role is the service's job.
        devicesRepository.givenDevice(sensor, actuator)

        // When
        val result = sut.execute(provider, status, SENSOR).shouldBeRight()

        // Then
        withClue("feature=SENSOR must keep only devices whose model resolves to the SENSOR role via the catalog") {
            result.shouldContainExactly(sensor)
        }
    }

    @Test
    fun `execute() without a feature filter returns every device the repository returns`() {
        // Given
        val provider = Provider.SWITCHBOT
        val status = DeviceStatus.PAIRED
        val sensor = aDevice(name = "sensor-device", provider = provider, status = status, model = sensorModel)
        val actuator = aDevice(name = "actuator-device", provider = provider, status = status, model = actuatorModel)
        // Devices outside the provider and status filters show that the service passes both to the repository.
        val otherProvider = aDevice(provider = Provider.NETATMO, status = status, model = sensorModel)
        val otherStatus = aDevice(provider = provider, status = DeviceStatus.DETACHED, model = sensorModel)
        devicesRepository.givenDevice(sensor, actuator, otherProvider, otherStatus)

        // When
        val result = sut.execute(provider, status, feature = null).shouldBeRight()

        // Then
        withClue("a null feature filter must not drop any device") {
            result.shouldContainExactly(sensor, actuator)
        }
    }
}
