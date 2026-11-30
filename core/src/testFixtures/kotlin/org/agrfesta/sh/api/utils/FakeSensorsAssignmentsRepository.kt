package org.agrfesta.sh.api.utils

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.SensorsAssignmentsRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.DevicesRepository
import org.agrfesta.sh.api.core.domain.failures.AssignmentRepositoryError
import org.agrfesta.sh.api.core.domain.failures.SameAreaAssignment
import org.agrfesta.sh.api.core.domain.failures.SensorAlreadyAssigned
import org.agrfesta.sh.api.core.domain.failures.SensorAssignmentFailure
import org.agrfesta.sh.api.core.domain.failures.SensorNotAssigned
import org.agrfesta.sh.api.core.domain.failures.SensorUnassignFailure
import java.util.UUID

/**
 * In-memory [SensorsAssignmentsRepository] for state-based tests: arrange with [givenAssignment], assert
 * on [storedAssignments]. [SensorsAssignmentsRepositoryContract] keeps its outcomes aligned with the JDBC
 * adapter. Like the adapter, the fake keeps the history: [unassign] ends the active assignment and keeps
 * it, and a sensor has at most one active assignment. [assign] returns [AssignmentRepositoryError] when
 * [areas] does not hold the area or [devices] does not hold the sensor, as the adapter does on a foreign
 * key violation.
 */
class FakeSensorsAssignmentsRepository(
    private val areas: AreasRepository,
    private val devices: DevicesRepository
) : SensorsAssignmentsRepository {
    private val store = mutableListOf<SensorAssignment>()

    /** An assignment of a sensor to an area; [active] turns false when [unassign] ends it. */
    data class SensorAssignment(val areaId: UUID, val sensorId: UUID, val active: Boolean = true)

    /**
     * Stores an active assignment as it is, with no check of the area or the sensor.
     * Fails when the sensor already has an active assignment, a state the adapter never stores.
     */
    fun givenAssignment(areaId: UUID, sensorId: UUID) {
        require(store.none { it.sensorId == sensorId && it.active }) {
            "sensor $sensorId already has an active assignment"
        }
        store += SensorAssignment(areaId, sensorId)
    }

    /** Every assignment in insertion order, the ended ones included. */
    fun storedAssignments(): List<SensorAssignment> = store.toList()

    override fun assign(areaId: UUID, sensorId: UUID): Either<SensorAssignmentFailure, Unit> {
        if (areas.getAreaById(areaId).isLeft() || devices.getDeviceById(sensorId).isLeft()) {
            return AssignmentRepositoryError.left()
        }
        val activeAreaId = store.firstOrNull { it.sensorId == sensorId && it.active }?.areaId
        return when (activeAreaId) {
            areaId -> SameAreaAssignment.left()
            null -> store.add(SensorAssignment(areaId, sensorId)).let { Unit.right() }
            else -> SensorAlreadyAssigned.left()
        }
    }

    override fun unassign(areaId: UUID, sensorId: UUID): Either<SensorUnassignFailure, Unit> {
        val index = store.indexOfFirst { it.areaId == areaId && it.sensorId == sensorId && it.active }
        return if (index < 0) {
            SensorNotAssigned.left()
        } else {
            store[index] = store[index].copy(active = false)
            Unit.right()
        }
    }
}
