package org.agrfesta.sh.api.utils

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.SensorsAssignmentsRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.DevicesRepository
import org.agrfesta.sh.api.core.domain.failures.AssignmentRepositoryError
import org.agrfesta.sh.api.core.domain.failures.SameAreaAssignment
import org.agrfesta.sh.api.core.domain.failures.SensorAlreadyAssigned
import org.agrfesta.sh.api.core.domain.failures.SensorNotAssigned
import org.agrfesta.sh.api.domain.aSensorProviderData
import org.agrfesta.sh.api.domain.anArea
import org.agrfesta.test.mothers.aRandomUniqueString
import org.junit.jupiter.api.Test
import java.util.UUID

/**
 * Domain outcomes of [SensorsAssignmentsRepository], run on every implementation of the port.
 * Every test starts from empty repositories; the area and the device that the foreign keys require are
 * created through [areas] and [devices].
 * `docs/TDD_WORKFLOW.md` § Contract tests of a fake owns the rules of a contract test.
 */
abstract class SensorsAssignmentsRepositoryContract {

    protected abstract val sut: SensorsAssignmentsRepository
    protected abstract val areas: AreasRepository
    protected abstract val devices: DevicesRepository

    // assign()

    @Test
    fun `assign() Returns AssignmentRepositoryError when area is missing`() {
        val sensorId = storedSensor()

        sut.assign(UUID.randomUUID(), sensorId)
            .shouldBeLeft() shouldBe AssignmentRepositoryError
    }

    @Test
    fun `assign() Returns AssignmentRepositoryError when device is missing`() {
        val areaId = storedArea()

        sut.assign(areaId, UUID.randomUUID())
            .shouldBeLeft() shouldBe AssignmentRepositoryError
    }

    @Test
    fun `assign() Returns SameAreaAssignment when sensor is already assigned to that area`() {
        val areaId = storedArea()
        val sensorId = storedSensor()
        sut.assign(areaId, sensorId).shouldBeRight()

        sut.assign(areaId, sensorId)
            .shouldBeLeft() shouldBe SameAreaAssignment
    }

    @Test
    fun `assign() Returns SensorAlreadyAssigned when sensor is already assigned to another area`() {
        val areaId = storedArea()
        val anotherAreaId = storedArea()
        val sensorId = storedSensor()
        sut.assign(anotherAreaId, sensorId).shouldBeRight()

        sut.assign(areaId, sensorId)
            .shouldBeLeft() shouldBe SensorAlreadyAssigned
    }

    @Test
    fun `assign() Assigns sensor to area`() {
        val areaId = storedArea()
        val sensorId = storedSensor()

        sut.assign(areaId, sensorId).shouldBeRight()

        withClue("a second assignment to the same area should find the sensor already assigned") {
            sut.assign(areaId, sensorId).shouldBeLeft() shouldBe SameAreaAssignment
        }
    }

    @Test
    fun `assign() Assigns sensor to another area after it is unassigned`() {
        val areaId = storedArea()
        val anotherAreaId = storedArea()
        val sensorId = storedSensor()
        sut.assign(areaId, sensorId).shouldBeRight()
        sut.unassign(areaId, sensorId).shouldBeRight()

        sut.assign(anotherAreaId, sensorId).shouldBeRight()

        withClue("the sensor should be actively assigned to the new area only") {
            sut.unassign(areaId, sensorId).shouldBeLeft() shouldBe SensorNotAssigned
            sut.assign(anotherAreaId, sensorId).shouldBeLeft() shouldBe SameAreaAssignment
        }
    }

    // unassign()

    @Test
    fun `unassign() Ends the active assignment of the sensor to the area`() {
        val areaId = storedArea()
        val sensorId = storedSensor()
        sut.assign(areaId, sensorId).shouldBeRight()

        sut.unassign(areaId, sensorId).shouldBeRight()

        withClue("a second unassignment should find no active assignment") {
            sut.unassign(areaId, sensorId).shouldBeLeft() shouldBe SensorNotAssigned
        }
    }

    @Test
    fun `unassign() Returns SensorNotAssigned when no active assignment exists for this area`() {
        val areaId = storedArea()
        val sensorId = storedSensor()

        sut.unassign(areaId, sensorId)
            .shouldBeLeft() shouldBe SensorNotAssigned
    }

    private fun storedArea(): UUID =
        anArea(name = aRandomUniqueString()).also { areas.save(it).shouldBeRight() }.uuid

    private fun storedSensor(): UUID =
        UUID.randomUUID().also { devices.create(it, aSensorProviderData()).shouldBeRight() }
}
