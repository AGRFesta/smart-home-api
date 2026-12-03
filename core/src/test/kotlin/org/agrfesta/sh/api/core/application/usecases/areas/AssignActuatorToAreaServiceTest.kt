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
import org.agrfesta.sh.api.core.domain.failures.NotAnActuator
import org.agrfesta.sh.api.domain.aDevice
import org.agrfesta.sh.api.domain.aDevicePrototype
import org.agrfesta.sh.api.domain.anArea
import org.agrfesta.sh.api.utils.FakeActuatorsAssignmentsRepository
import org.agrfesta.sh.api.utils.FakeActuatorsAssignmentsRepository.ActuatorAssignment
import org.agrfesta.sh.api.utils.FakeAreasRepository
import org.agrfesta.sh.api.utils.FakeDevicesRepository
import org.junit.jupiter.api.Test
import java.util.UUID

class AssignActuatorToAreaServiceTest {
    private val areasRepository = FakeAreasRepository()
    private val devicesRepository = FakeDevicesRepository()
    private val actuatorsAssignmentsRepository = FakeActuatorsAssignmentsRepository(areasRepository, devicesRepository)

    private val actuatorModel = DeviceModel("test/actuator")
    private val sensorModel = DeviceModel("test/sensor")
    private val catalog = DeviceModelCatalog(
        listOf(
            aDevicePrototype(model = actuatorModel, roles = setOf(ACTUATOR)),
            aDevicePrototype(model = sensorModel, roles = setOf(SENSOR))
        )
    )

    private val heatingEvaluationRequester: HeatingEvaluationRequester = mockk(relaxUnitFun = true)

    private val sut = AssignActuatorToAreaService(
        areasRepository,
        devicesRepository,
        actuatorsAssignmentsRepository,
        catalog,
        heatingEvaluationRequester
    )

    @Test fun `execute() requests a heating evaluation after assigning the actuator`() {
        // Given
        val area = anArea().also { areasRepository.givenArea(it) }
        val device = aDevice(model = actuatorModel).also { devicesRepository.givenDevice(it) }

        // When
        sut.execute(areaId = area.uuid, deviceId = device.uuid)

        // Then
        verify(exactly = 1) { heatingEvaluationRequester.request() }
    }

    @Test fun `execute() requests no heating evaluation when the device is not an actuator`() {
        // Given
        val area = anArea().also { areasRepository.givenArea(it) }
        val device = aDevice(model = sensorModel).also { devicesRepository.givenDevice(it) }

        // When
        val result = sut.execute(areaId = area.uuid, deviceId = device.uuid)

        // Then
        result.shouldBeLeft().shouldBeInstanceOf<NotAnActuator>()
        verify(exactly = 0) { heatingEvaluationRequester.request() }
    }

    @Test fun `execute() returns Right(Unit) when the device model has the ACTUATOR role`() {
        val area = anArea().also { areasRepository.givenArea(it) }
        val device = aDevice(model = actuatorModel).also { devicesRepository.givenDevice(it) }

        sut.execute(areaId = area.uuid, deviceId = device.uuid)
            .shouldBeRight()

        withClue("the actuator should be assigned to the area") {
            actuatorsAssignmentsRepository.storedAssignments()
                .shouldContainExactly(ActuatorAssignment(areaId = area.uuid, actuatorId = device.uuid))
        }
    }

    @Test fun `execute() returns NotAnActuator when the device model lacks the ACTUATOR role`() {
        val area = anArea().also { areasRepository.givenArea(it) }
        val device = aDevice(model = sensorModel).also { devicesRepository.givenDevice(it) }

        sut.execute(areaId = area.uuid, deviceId = device.uuid)
            .shouldBeLeft()
            .shouldBeInstanceOf<NotAnActuator>().also {
                it.deviceId shouldBe device.uuid
                it.roles shouldBe setOf(SENSOR)
            }

        withClue("a device that is not an actuator should not be assigned") {
            actuatorsAssignmentsRepository.storedAssignments().shouldBeEmpty()
        }
    }

    @Test fun `execute() returns NotAnActuator with empty roles when the device model is unknown`() {
        val area = anArea().also { areasRepository.givenArea(it) }
        val device = aDevice(model = DeviceModel("test/unknown")).also { devicesRepository.givenDevice(it) }

        sut.execute(areaId = area.uuid, deviceId = device.uuid)
            .shouldBeLeft()
            .shouldBeInstanceOf<NotAnActuator>().also {
                it.deviceId shouldBe device.uuid
                it.roles shouldBe emptySet()
            }

        withClue("a device of an unknown model should not be assigned") {
            actuatorsAssignmentsRepository.storedAssignments().shouldBeEmpty()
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
            actuatorsAssignmentsRepository.storedAssignments().shouldBeEmpty()
        }
    }

    @Test fun `execute() returns AreaNotFound when area does not exist`() {
        val areaId = UUID.randomUUID()
        val device = aDevice(model = actuatorModel).also { devicesRepository.givenDevice(it) }

        sut.execute(areaId = areaId, deviceId = device.uuid)
            .shouldBeLeft()
            .shouldBeInstanceOf<AreaNotFound>()
            .missingAreaId shouldBe areaId

        withClue("an actuator should not be assigned to a missing area") {
            actuatorsAssignmentsRepository.storedAssignments().shouldBeEmpty()
        }
    }
}
