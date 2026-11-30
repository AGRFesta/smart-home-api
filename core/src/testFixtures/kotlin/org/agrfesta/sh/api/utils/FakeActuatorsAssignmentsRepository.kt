package org.agrfesta.sh.api.utils

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.ActuatorsAssignmentsRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.DevicesRepository
import org.agrfesta.sh.api.core.domain.failures.ActuatorAssignmentFailure
import org.agrfesta.sh.api.core.domain.failures.ActuatorNotAssigned
import org.agrfesta.sh.api.core.domain.failures.ActuatorUnassignFailure
import org.agrfesta.sh.api.core.domain.failures.AssignmentRepositoryError
import org.agrfesta.sh.api.core.domain.failures.SameAreaAssignment
import java.util.UUID

/**
 * In-memory [ActuatorsAssignmentsRepository] for state-based tests: arrange with [givenAssignment], assert
 * on [storedAssignments]. [ActuatorsAssignmentsRepositoryContract] keeps its outcomes aligned with the JDBC
 * adapter. Like the adapter, the fake assigns an actuator to several areas, and [unassign] removes the
 * assignment. [assign] returns [AssignmentRepositoryError] when [areas] does not hold the area or
 * [devices] does not hold the actuator, as the adapter does on a foreign key violation.
 */
class FakeActuatorsAssignmentsRepository(
    private val areas: AreasRepository,
    private val devices: DevicesRepository
) : ActuatorsAssignmentsRepository {
    private val store = linkedSetOf<ActuatorAssignment>()

    /** An assignment of an actuator to an area. */
    data class ActuatorAssignment(val areaId: UUID, val actuatorId: UUID)

    /**
     * Stores an assignment as it is, with no check of the area or the actuator.
     * Fails on an assignment already stored, which the `UNIQUE (area_uuid, device_uuid)` constraint rejects.
     */
    fun givenAssignment(areaId: UUID, actuatorId: UUID) {
        require(store.add(ActuatorAssignment(areaId, actuatorId))) {
            "actuator $actuatorId is already assigned to area $areaId"
        }
    }

    /** Every assignment in insertion order. */
    fun storedAssignments(): List<ActuatorAssignment> = store.toList()

    override fun assign(areaId: UUID, actuatorId: UUID): Either<ActuatorAssignmentFailure, Unit> {
        val assignment = ActuatorAssignment(areaId, actuatorId)
        return when {
            areas.getAreaById(areaId).isLeft() || devices.getDeviceById(actuatorId).isLeft() ->
                AssignmentRepositoryError.left()
            assignment in store -> SameAreaAssignment.left()
            else -> store.add(assignment).let { Unit.right() }
        }
    }

    override fun unassign(areaId: UUID, actuatorId: UUID): Either<ActuatorUnassignFailure, Unit> =
        if (store.remove(ActuatorAssignment(areaId, actuatorId))) Unit.right() else ActuatorNotAssigned.left()
}
