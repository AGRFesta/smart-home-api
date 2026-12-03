package org.agrfesta.sh.api.core.application.usecases.areas

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.mockk
import io.mockk.verify
import org.agrfesta.sh.api.core.application.devices.DeviceModelCatalog
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingEvaluationRequester
import org.agrfesta.sh.api.core.domain.devices.DeviceFeature.ACTUATOR
import org.agrfesta.sh.api.core.domain.devices.DeviceFeature.SENSOR
import org.agrfesta.sh.api.core.domain.devices.DeviceModel
import org.agrfesta.sh.api.core.domain.failures.AreaNotFound
import org.agrfesta.sh.api.core.domain.failures.DeviceNotFound
import org.agrfesta.sh.api.core.domain.failures.NotASensor
import org.agrfesta.sh.api.domain.aDevice
import org.agrfesta.sh.api.domain.aDevicePrototype
import org.agrfesta.sh.api.domain.anArea
import org.agrfesta.sh.api.utils.FakeAreasRepository
import org.agrfesta.sh.api.utils.FakeDevicesRepository
import org.agrfesta.sh.api.utils.FakeSensorsAssignmentsRepository
import org.agrfesta.sh.api.utils.FakeSensorsAssignmentsRepository.SensorAssignment
import org.junit.jupiter.api.Test
import java.util.UUID

class AssignSensorToAreaServiceTest {
    private val areasRepository = FakeAreasRepository()
    private val devicesRepository = FakeDevicesRepository()
    private val sensorsAssignmentsRepository = FakeSensorsAssignmentsRepository(areasRepository, devicesRepository)

    private val sensorModel = DeviceModel("test/sensor")
    private val actuatorModel = DeviceModel("test/actuator")
    private val catalog = DeviceModelCatalog(
        listOf(
            aDevicePrototype(model = sensorModel, roles = setOf(SENSOR)),
            aDevicePrototype(model = actuatorModel, roles = setOf(ACTUATOR))
        )
    )

    private val heatingEvaluationRequester: HeatingEvaluationRequester = mockk(relaxUnitFun = true)

    private val sut = AssignSensorToAreaService(
        areasRepository,
        devicesRepository,
        sensorsAssignmentsRepository,
        catalog,
        heatingEvaluationRequester
    )

    @Test fun `execute() requests a heating evaluation after assigning the sensor`() {
        // Given
        val area = anArea().also { areasRepository.givenArea(it) }
        val device = aDevice(model = sensorModel).also { devicesRepository.givenDevice(it) }

        // When
        sut.execute(areaId = area.uuid, deviceId = device.uuid)

        // Then
        verify(exactly = 1) { heatingEvaluationRequester.request() }
    }

    @Test fun `execute() requests no heating evaluation when the device is not a sensor`() {
        // Given
        val area = anArea().also { areasRepository.givenArea(it) }
        val device = aDevice(model = actuatorModel).also { devicesRepository.givenDevice(it) }

        // When
        val result = sut.execute(areaId = area.uuid, deviceId = device.uuid)

        // Then
        result.shouldBeLeft().shouldBeInstanceOf<NotASensor>()
        verify(exactly = 0) { heatingEvaluationRequester.request() }
    }

    @Test fun `execute() returns Right(Unit) when the device model has the SENSOR role`() {
        val area = anArea().also { areasRepository.givenArea(it) }
        val device = aDevice(model = sensorModel).also { devicesRepository.givenDevice(it) }

        sut.execute(areaId = area.uuid, deviceId = device.uuid)
            .shouldBeRight()

        withClue("the sensor should be actively assigned to the area") {
            sensorsAssignmentsRepository.storedAssignments()
                .shouldContainExactly(SensorAssignment(areaId = area.uuid, sensorId = device.uuid))
        }
    }

    @Test fun `execute() returns NotASensor when the device model lacks the SENSOR role`() {
        val area = anArea().also { areasRepository.givenArea(it) }
        val device = aDevice(model = actuatorModel).also { devicesRepository.givenDevice(it) }

        sut.execute(areaId = area.uuid, deviceId = device.uuid)
            .shouldBeLeft()
            .shouldBeInstanceOf<NotASensor>().also {
                it.deviceId shouldBe device.uuid
                it.roles shouldBe setOf(ACTUATOR)
            }

        withClue("a device that is not a sensor should not be assigned") {
            sensorsAssignmentsRepository.storedAssignments().shouldBeEmpty()
        }
    }

    @Test fun `execute() returns NotASensor with empty roles when the device model is unknown`() {
        val area = anArea().also { areasRepository.givenArea(it) }
        val device = aDevice(model = DeviceModel("test/unknown")).also { devicesRepository.givenDevice(it) }

        sut.execute(areaId = area.uuid, deviceId = device.uuid)
            .shouldBeLeft()
            .shouldBeInstanceOf<NotASensor>().also {
                it.deviceId shouldBe device.uuid
                it.roles shouldBe emptySet()
            }

        withClue("a device of an unknown model should not be assigned") {
            sensorsAssignmentsRepository.storedAssignments().shouldBeEmpty()
        }
    }

    @Test fun `execute() returns DeviceNotFound when device does not exist`() {
        val area = anArea().also { areasRepository.givenArea(it) }
        val deviceId = UUID.randomUUID()

        sut.execute(areaId = area.uuid, deviceId = deviceId)
            .shouldBeLeft()
            .shouldBeInstanceOf<DeviceNotFound>()
            .missingDeviceId shouldBe deviceId

        withClue("a missing device should not be assigned") {
            sensorsAssignmentsRepository.storedAssignments().shouldBeEmpty()
        }
    }

    @Test fun `execute() returns AreaNotFound when area does not exist`() {
        val areaId = UUID.randomUUID()
        val device = aDevice(model = sensorModel).also { devicesRepository.givenDevice(it) }

        sut.execute(areaId = areaId, deviceId = device.uuid)
            .shouldBeLeft()
            .shouldBeInstanceOf<AreaNotFound>()
            .missingAreaId shouldBe areaId

        withClue("a sensor should not be assigned to a missing area") {
            sensorsAssignmentsRepository.storedAssignments().shouldBeEmpty()
        }
    }
}
