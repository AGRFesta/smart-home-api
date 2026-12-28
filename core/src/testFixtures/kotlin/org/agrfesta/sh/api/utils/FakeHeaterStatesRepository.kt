package org.agrfesta.sh.api.utils

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.DevicesRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeaterStatesRepository
import org.agrfesta.sh.api.core.domain.failures.HeaterStatesRepositoryError
import java.util.UUID

/**
 * In-memory [HeaterStatesRepository] for state-based tests: arrange with [givenState], assert on
 * [storedStates]. [HeaterStatesRepositoryContract] keeps its outcomes aligned with the JDBC adapter: [save]
 * returns [HeaterStatesRepositoryError] when [devices] does not hold the row that the foreign key requires.
 * [givenReadFails] makes every later [findAll] return [HeaterStatesRepositoryError]; [givenSaveFails] makes
 * every later [save] of that heater return [HeaterStatesRepositoryError] and store nothing.
 */
class FakeHeaterStatesRepository(private val devices: DevicesRepository) : HeaterStatesRepository {
    private val states = mutableMapOf<UUID, Boolean>()
    private val failingSaves = mutableSetOf<UUID>()
    private var readFails = false

    /** Stores the state with no check that the heater is a persisted device. */
    fun givenState(heaterId: UUID, isOn: Boolean) {
        states[heaterId] = isOn
    }

    fun givenReadFails() {
        readFails = true
    }

    fun givenSaveFails(heaterId: UUID) {
        failingSaves += heaterId
    }

    /** The stored state of every heater, by heater id. */
    fun storedStates(): Map<UUID, Boolean> = states.toMap()

    override fun save(heaterId: UUID, isOn: Boolean): Either<HeaterStatesRepositoryError, Unit> =
        if (heaterId in failingSaves) {
            HeaterStatesRepositoryError.left()
        } else {
            devices.getDeviceById(heaterId)
                .mapLeft { HeaterStatesRepositoryError }
                .map { states[heaterId] = isOn }
        }

    override fun findAll(): Either<HeaterStatesRepositoryError, Map<UUID, Boolean>> =
        if (readFails) HeaterStatesRepositoryError.left() else states.toMap().right()
}
