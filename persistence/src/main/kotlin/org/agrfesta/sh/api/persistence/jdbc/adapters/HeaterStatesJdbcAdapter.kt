package org.agrfesta.sh.api.persistence.jdbc.adapters

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeaterStatesRepository
import org.agrfesta.sh.api.core.domain.failures.HeaterStatesRepositoryError
import org.agrfesta.sh.api.persistence.jdbc.repositories.HeaterStatesJdbcRepository
import org.agrfesta.sh.api.utils.LoggerDelegate
import org.springframework.dao.DataAccessException
import org.springframework.stereotype.Service
import java.util.UUID

@Service
class HeaterStatesJdbcAdapter(
    private val heaterStatesRepository: HeaterStatesJdbcRepository
) : HeaterStatesRepository {
    private val logger by LoggerDelegate()

    override fun save(heaterId: UUID, isOn: Boolean): Either<HeaterStatesRepositoryError, Unit> = try {
        heaterStatesRepository.save(heaterId, isOn).right()
    } catch (e: DataAccessException) {
        logger.error("Failed to save the state of heater '$heaterId' (on: $isOn)", e)
        HeaterStatesRepositoryError.left()
    }

    override fun findAll(): Either<HeaterStatesRepositoryError, Map<UUID, Boolean>> = try {
        heaterStatesRepository.findAll().right()
    } catch (e: DataAccessException) {
        logger.error("Failed to read the states of the heaters", e)
        HeaterStatesRepositoryError.left()
    }
}
