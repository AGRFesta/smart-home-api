package org.agrfesta.sh.api.utils

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.ActuatorsAssignmentsRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.DevicesRepository
import org.agrfesta.sh.api.core.domain.failures.ActuatorNotAssigned
import org.agrfesta.sh.api.core.domain.failures.AssignmentRepositoryError
import org.agrfesta.sh.api.core.domain.failures.SameAreaAssignment
import org.agrfesta.sh.api.domain.anActuatorProviderData
import org.agrfesta.sh.api.domain.anArea
import org.agrfesta.test.mothers.aRandomUniqueString
import org.junit.jupiter.api.Test
import java.util.UUID

/**
 * Domain outcomes of [ActuatorsAssignmentsRepository], run on every implementation of the port.
 * Every test starts from empty repositories; the area and the device that the foreign keys require are
 * created through [areas] and [devices].
 * `docs/TDD_WORKFLOW.md` § Contract tests of a fake owns the rules of a contract test.
 */
abstract class ActuatorsAssignmentsRepositoryContract {

    protected abstract val sut: ActuatorsAssignmentsRepository
    protected abstract val areas: AreasRepository
    protected abstract val devices: DevicesRepository

    // assign()

    @Test
    fun `assign() Returns AssignmentRepositoryError when area is missing`() {
        val actuatorId = storedActuator()

        sut.assign(UUID.randomUUID(), actuatorId)
            .shouldBeLeft() shouldBe AssignmentRepositoryError
    }

    @Test
    fun `assign() Returns AssignmentRepositoryError when device is missing`() {
        val areaId = storedArea()

        sut.assign(areaId, UUID.randomUUID())
            .shouldBeLeft() shouldBe AssignmentRepositoryError
    }

    @Test
    fun `assign() Returns SameAreaAssignment when actuator is already assigned to that area`() {
        val areaId = storedArea()
        val actuatorId = storedActuator()
        sut.assign(areaId, actuatorId).shouldBeRight()

        sut.assign(areaId, actuatorId)
            .shouldBeLeft() shouldBe SameAreaAssignment
    }

    @Test
    fun `assign() Assigns actuator to area`() {
        val areaId = storedArea()
        val actuatorId = storedActuator()

        sut.assign(areaId, actuatorId).shouldBeRight()

        withClue("a second assignment to the same area should find the assignment") {
            sut.assign(areaId, actuatorId).shouldBeLeft() shouldBe SameAreaAssignment
        }
        withClue("an unassignment from the same area should find the assignment") {
            sut.unassign(areaId, actuatorId).shouldBeRight()
        }
    }

    @Test
    fun `assign() Assigns actuator to a second area and keeps the first one`() {
        val areaId = storedArea()
        val anotherAreaId = storedArea()
        val actuatorId = storedActuator()
        sut.assign(anotherAreaId, actuatorId).shouldBeRight()

        sut.assign(areaId, actuatorId).shouldBeRight()

        withClue("the actuator should stay assigned to the first area") {
            sut.assign(anotherAreaId, actuatorId).shouldBeLeft() shouldBe SameAreaAssignment
        }
    }

    // unassign()

    @Test
    fun `unassign() Removes the assignment of the actuator to the area`() {
        val areaId = storedArea()
        val actuatorId = storedActuator()
        sut.assign(areaId, actuatorId).shouldBeRight()

        sut.unassign(areaId, actuatorId).shouldBeRight()

        withClue("a second unassignment should find no assignment") {
            sut.unassign(areaId, actuatorId).shouldBeLeft() shouldBe ActuatorNotAssigned
        }
    }

    @Test
    fun `unassign() Returns ActuatorNotAssigned when no assignment exists for this area`() {
        val areaId = storedArea()
        val actuatorId = storedActuator()

        sut.unassign(areaId, actuatorId)
            .shouldBeLeft() shouldBe ActuatorNotAssigned
    }

    @Test
    fun `unassign() Returns ActuatorNotAssigned and keeps the assignment when actuator is assigned to another area`() {
        val areaId = storedArea()
        val anotherAreaId = storedArea()
        val actuatorId = storedActuator()
        sut.assign(anotherAreaId, actuatorId).shouldBeRight()

        sut.unassign(areaId, actuatorId)
            .shouldBeLeft() shouldBe ActuatorNotAssigned

        withClue("the actuator should stay assigned to the other area") {
            sut.assign(anotherAreaId, actuatorId).shouldBeLeft() shouldBe SameAreaAssignment
        }
    }

    private fun storedArea(): UUID =
        anArea(name = aRandomUniqueString()).also { areas.save(it).shouldBeRight() }.uuid

    private fun storedActuator(): UUID =
        UUID.randomUUID().also { devices.create(it, anActuatorProviderData()).shouldBeRight() }
}
