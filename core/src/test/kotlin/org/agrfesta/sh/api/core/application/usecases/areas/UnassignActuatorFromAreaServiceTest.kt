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
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingEvaluationRequester
import org.agrfesta.sh.api.core.domain.failures.ActuatorNotAssigned
import org.agrfesta.sh.api.core.domain.failures.AreaNotFound
import org.agrfesta.sh.api.core.domain.failures.DeviceNotFound
import org.agrfesta.sh.api.domain.anActuator
import org.agrfesta.sh.api.domain.anArea
import org.agrfesta.sh.api.utils.FakeActuatorsAssignmentsRepository
import org.agrfesta.sh.api.utils.FakeActuatorsAssignmentsRepository.ActuatorAssignment
import org.agrfesta.sh.api.utils.FakeAreasRepository
import org.agrfesta.sh.api.utils.FakeDevicesRepository
import org.junit.jupiter.api.Test
import java.util.UUID

class UnassignActuatorFromAreaServiceTest {
    private val areasRepository = FakeAreasRepository()
    private val devicesRepository = FakeDevicesRepository()
    private val actuatorsAssignmentsRepository = FakeActuatorsAssignmentsRepository(areasRepository, devicesRepository)

    private val heatingEvaluationRequester: HeatingEvaluationRequester = mockk(relaxUnitFun = true)

    private val sut = UnassignActuatorFromAreaService(
        areasRepository,
        devicesRepository,
        actuatorsAssignmentsRepository,
        heatingEvaluationRequester
    )

    @Test fun `execute() requests a heating evaluation after unassigning the actuator`() {
        // Given
        val area = anArea().also { areasRepository.givenArea(it) }
        val device = anActuator().also { devicesRepository.givenDevice(it) }
        actuatorsAssignmentsRepository.givenAssignment(area.uuid, device.uuid)

        // When
        sut.execute(areaId = area.uuid, deviceId = device.uuid)

        // Then
        verify(exactly = 1) { heatingEvaluationRequester.request() }
    }

    @Test fun `execute() requests no heating evaluation when the actuator is not assigned to the area`() {
        // Given
        val area = anArea().also { areasRepository.givenArea(it) }
        val device = anActuator().also { devicesRepository.givenDevice(it) }

        // When
        val result = sut.execute(areaId = area.uuid, deviceId = device.uuid)

        // Then
        result.shouldBeLeft().shouldBe(ActuatorNotAssigned)
        verify(exactly = 0) { heatingEvaluationRequester.request() }
    }

    @Test fun `execute() returns Right(Unit) on success`() {
        val area = anArea().also { areasRepository.givenArea(it) }
        val device = anActuator().also { devicesRepository.givenDevice(it) }
        actuatorsAssignmentsRepository.givenAssignment(area.uuid, device.uuid)

        sut.execute(areaId = area.uuid, deviceId = device.uuid)
            .shouldBeRight()

        withClue("the assignment of the actuator to the area should be removed") {
            actuatorsAssignmentsRepository.storedAssignments().shouldBeEmpty()
        }
    }

    @Test fun `execute() returns ActuatorNotAssigned when no assignment found for this area`() {
        val area = anArea().also { areasRepository.givenArea(it) }
        val otherArea = anArea().also { areasRepository.givenArea(it) }
        val device = anActuator().also { devicesRepository.givenDevice(it) }
        actuatorsAssignmentsRepository.givenAssignment(otherArea.uuid, device.uuid)

        sut.execute(areaId = area.uuid, deviceId = device.uuid)
            .shouldBeLeft()
            .shouldBe(ActuatorNotAssigned)

        withClue("the assignment of the actuator to another area should stay in place") {
            actuatorsAssignmentsRepository.storedAssignments()
                .shouldContainExactly(ActuatorAssignment(areaId = otherArea.uuid, actuatorId = device.uuid))
        }
    }

    @Test fun `execute() returns DeviceNotFound when device does not exist`() {
        val area = anArea().also { areasRepository.givenArea(it) }
        val deviceId = UUID.randomUUID()
        actuatorsAssignmentsRepository.givenAssignment(area.uuid, deviceId)

        sut.execute(areaId = area.uuid, deviceId = deviceId)
            .shouldBeLeft()
            .shouldBeInstanceOf<DeviceNotFound>()
            .missingDeviceId shouldBe deviceId

        withClue("the assignment of a missing device should stay in place") {
            actuatorsAssignmentsRepository.storedAssignments()
                .shouldContainExactly(ActuatorAssignment(areaId = area.uuid, actuatorId = deviceId))
        }
    }

    @Test fun `execute() returns AreaNotFound when area does not exist`() {
        val areaId = UUID.randomUUID()
        val device = anActuator().also { devicesRepository.givenDevice(it) }
        actuatorsAssignmentsRepository.givenAssignment(areaId, device.uuid)

        sut.execute(areaId = areaId, deviceId = device.uuid)
            .shouldBeLeft()
            .shouldBeInstanceOf<AreaNotFound>()
            .missingAreaId shouldBe areaId

        withClue("the assignment to a missing area should stay in place") {
            actuatorsAssignmentsRepository.storedAssignments()
                .shouldContainExactly(ActuatorAssignment(areaId = areaId, actuatorId = device.uuid))
        }
    }
}
