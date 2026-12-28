package org.agrfesta.sh.api.core.application.ports.outbounds.heating

import arrow.core.Either
import org.agrfesta.sh.api.core.domain.failures.HeaterStatesRepositoryError
import java.util.UUID

/** Whether each heater is on, according to the last command it executed. */
interface HeaterStatesRepository {

    /**
     * Stores whether the heater [heaterId] is on, in place of its stored state, if any.
     *
     * @return [Either.Left] with [HeaterStatesRepositoryError] if the heater is not a persisted device or a
     * persistence error occurs.
     */
    fun save(heaterId: UUID, isOn: Boolean): Either<HeaterStatesRepositoryError, Unit>

    /**
     * Retrieves whether each heater is on, by heater id. A heater whose state was never stored is absent.
     *
     * @return [Either.Left] with [HeaterStatesRepositoryError] if a persistence error occurs.
     */
    fun findAll(): Either<HeaterStatesRepositoryError, Map<UUID, Boolean>>
}
