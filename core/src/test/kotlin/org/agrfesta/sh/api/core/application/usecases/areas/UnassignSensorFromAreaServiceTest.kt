package org.agrfesta.sh.api.core.application.usecases.areas

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.mockk
import io.mockk.verify
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingEvaluationRequester
import org.agrfesta.sh.api.core.domain.failures.AreaNotFound
import org.agrfesta.sh.api.core.domain.failures.DeviceNotFound
import org.agrfesta.sh.api.core.domain.failures.SensorNotAssigned
import org.agrfesta.sh.api.domain.aSensor
import org.agrfesta.sh.api.domain.anArea
import org.agrfesta.sh.api.utils.FakeAreasRepository
import org.agrfesta.sh.api.utils.FakeDevicesRepository
import org.agrfesta.sh.api.utils.FakeSensorsAssignmentsRepository
import org.agrfesta.sh.api.utils.FakeSensorsAssignmentsRepository.SensorAssignment
import org.junit.jupiter.api.Test
import java.util.UUID

class UnassignSensorFromAreaServiceTest {
    private val areasRepository = FakeAreasRepository()
    private val devicesRepository = FakeDevicesRepository()
    private val sensorsAssignmentsRepository = FakeSensorsAssignmentsRepository(areasRepository, devicesRepository)

    private val heatingEvaluationRequester: HeatingEvaluationRequester = mockk(relaxUnitFun = true)

    private val sut = UnassignSensorFromAreaService(
        areasRepository,
        devicesRepository,
        sensorsAssignmentsRepository,
        heatingEvaluationRequester
    )

    @Test fun `execute() requests a heating evaluation after unassigning the sensor`() {
        // Given
        val area = anArea().also { areasRepository.givenArea(it) }
        val device = aSensor().also { devicesRepository.givenDevice(it) }
        sensorsAssignmentsRepository.givenAssignment(area.uuid, device.uuid)

        // When
        sut.execute(areaId = area.uuid, deviceId = device.uuid)

        // Then
        verify(exactly = 1) { heatingEvaluationRequester.request() }
    }

    @Test fun `execute() requests no heating evaluation when the sensor is not assigned to the area`() {
        // Given
        val area = anArea().also { areasRepository.givenArea(it) }
        val device = aSensor().also { devicesRepository.givenDevice(it) }

        // When
        val result = sut.execute(areaId = area.uuid, deviceId = device.uuid)

        // Then
        result.shouldBeLeft().shouldBe(SensorNotAssigned)
        verify(exactly = 0) { heatingEvaluationRequester.request() }
    }

    @Test fun `execute() returns Right(Unit) on success`() {
        val area = anArea().also { areasRepository.givenArea(it) }
        val device = aSensor().also { devicesRepository.givenDevice(it) }
        sensorsAssignmentsRepository.givenAssignment(area.uuid, device.uuid)

        sut.execute(areaId = area.uuid, deviceId = device.uuid)
            .shouldBeRight()

        withClue("the assignment of the sensor to the area should be ended") {
            sensorsAssignmentsRepository.storedAssignments()
                .shouldContainExactly(SensorAssignment(areaId = area.uuid, sensorId = device.uuid, active = false))
        }
    }

    @Test fun `execute() returns SensorNotAssigned when no active assignment found for this area`() {
        val area = anArea().also { areasRepository.givenArea(it) }
        val otherArea = anArea().also { areasRepository.givenArea(it) }
        val device = aSensor().also { devicesRepository.givenDevice(it) }
        sensorsAssignmentsRepository.givenAssignment(otherArea.uuid, device.uuid)

        sut.execute(areaId = area.uuid, deviceId = device.uuid)
            .shouldBeLeft()
            .shouldBe(SensorNotAssigned)

        withClue("the active assignment of the sensor to another area should stay active") {
            sensorsAssignmentsRepository.storedAssignments()
                .shouldContainExactly(SensorAssignment(areaId = otherArea.uuid, sensorId = device.uuid))
        }
    }

    @Test fun `execute() returns DeviceNotFound when device does not exist`() {
        val area = anArea().also { areasRepository.givenArea(it) }
        val deviceId = UUID.randomUUID()
        sensorsAssignmentsRepository.givenAssignment(area.uuid, deviceId)

        sut.execute(areaId = area.uuid, deviceId = deviceId)
            .shouldBeLeft()
            .shouldBeInstanceOf<DeviceNotFound>()
            .missingDeviceId shouldBe deviceId

        withClue("the assignment of a missing device should stay active") {
            sensorsAssignmentsRepository.storedAssignments()
                .shouldContainExactly(SensorAssignment(areaId = area.uuid, sensorId = deviceId))
        }
    }

    @Test fun `execute() returns AreaNotFound when area does not exist`() {
        val areaId = UUID.randomUUID()
        val device = aSensor().also { devicesRepository.givenDevice(it) }
        sensorsAssignmentsRepository.givenAssignment(areaId, device.uuid)

        sut.execute(areaId = areaId, deviceId = device.uuid)
            .shouldBeLeft()
            .shouldBeInstanceOf<AreaNotFound>()
            .missingAreaId shouldBe areaId

        withClue("the assignment to a missing area should stay active") {
            sensorsAssignmentsRepository.storedAssignments()
                .shouldContainExactly(SensorAssignment(areaId = areaId, sensorId = device.uuid))
        }
    }
}
