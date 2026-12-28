package org.agrfesta.sh.api.persistence.jdbc.adapters

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.AreaHeatingProfilesRepository
import org.agrfesta.sh.api.core.domain.failures.AreaNotFound
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileAssignmentFailure
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileNotFound
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileRepositoryError
import org.agrfesta.sh.api.core.domain.heating.HeatingProfile
import org.agrfesta.sh.api.persistence.AreaNotFoundException
import org.agrfesta.sh.api.persistence.HeatingProfileNotFoundException
import org.agrfesta.sh.api.persistence.jdbc.repositories.AreaHeatingProfilesJdbcRepository
import org.agrfesta.sh.api.persistence.jdbc.repositories.HeatingProfilesJdbcRepository
import org.agrfesta.sh.api.utils.LoggerDelegate
import org.springframework.dao.DataAccessException
import org.springframework.stereotype.Service
import java.util.UUID

@Service
class AreaHeatingProfilesJdbcAdapter(
    private val areaProfilesRepository: AreaHeatingProfilesJdbcRepository,
    private val profilesRepository: HeatingProfilesJdbcRepository
) : AreaHeatingProfilesRepository {
    private val logger by LoggerDelegate()

    override fun assign(areaId: UUID, profileId: UUID): Either<HeatingProfileAssignmentFailure, Unit> = try {
        areaProfilesRepository.save(areaId, profileId).right()
    } catch (_: AreaNotFoundException) {
        AreaNotFound(areaId).left()
    } catch (_: HeatingProfileNotFoundException) {
        HeatingProfileNotFound(profileId).left()
    } catch (e: DataAccessException) {
        logger.error("Failed to assign heating profile '$profileId' to area '$areaId'", e)
        HeatingProfileRepositoryError.left()
    }

    override fun findProfileOf(areaId: UUID): Either<HeatingProfileRepositoryError, HeatingProfile?> = try {
        areaProfilesRepository.findProfileIdOf(areaId)
            ?.let { profilesRepository.findProfile(it) }
            ?.let { it.toDomain(profilesRepository.findIntervalsOf(it.uuid)) }
            .right()
    } catch (e: DataAccessException) {
        logger.error("Failed to read the heating profile of area '$areaId'", e)
        HeatingProfileRepositoryError.left()
    } catch (e: IllegalArgumentException) {
        logger.error("The stored heating profile of area '$areaId' violates a domain rule", e)
        HeatingProfileRepositoryError.left()
    }

    override fun findNamesOfAreasFollowing(
        profileId: UUID
    ): Either<HeatingProfileRepositoryError, Collection<String>> = try {
        areaProfilesRepository.findNamesOfAreasFollowing(profileId).right()
    } catch (e: DataAccessException) {
        logger.error("Failed to read the areas that follow heating profile '$profileId'", e)
        HeatingProfileRepositoryError.left()
    }

    override fun remove(areaId: UUID): Either<HeatingProfileRepositoryError, Unit> = try {
        areaProfilesRepository.delete(areaId).right()
    } catch (e: DataAccessException) {
        logger.error("Failed to remove the heating profile of area '$areaId'", e)
        HeatingProfileRepositoryError.left()
    }
}
