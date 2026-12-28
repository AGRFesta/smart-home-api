package org.agrfesta.sh.api.persistence.jdbc.adapters

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingProfilesRepository
import org.agrfesta.sh.api.core.domain.areas.TemperatureInterval
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileCreationFailure
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileInUse
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileNameConflict
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileNotFound
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileRepositoryError
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileUpdateFailure
import org.agrfesta.sh.api.core.domain.failures.StoredHeatingProfileDeletionFailure
import org.agrfesta.sh.api.core.domain.heating.HeatingProfile
import org.agrfesta.sh.api.core.domain.heating.HeatingProfileName
import org.agrfesta.sh.api.persistence.HeatingProfileInUseException
import org.agrfesta.sh.api.persistence.jdbc.entities.HeatingProfileEntity
import org.agrfesta.sh.api.persistence.jdbc.entities.HeatingProfileIntervalEntity
import org.agrfesta.sh.api.persistence.jdbc.repositories.HeatingProfilesJdbcRepository
import org.agrfesta.sh.api.utils.LoggerDelegate
import org.springframework.dao.DataAccessException
import org.springframework.dao.DuplicateKeyException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.interceptor.TransactionAspectSupport
import java.util.UUID

@Service
class HeatingProfilesJdbcAdapter(
    private val profilesRepository: HeatingProfilesJdbcRepository
) : HeatingProfilesRepository {
    private val logger by LoggerDelegate()

    @Transactional
    override fun create(profile: HeatingProfile): Either<HeatingProfileCreationFailure, Unit> = try {
        if (profilesRepository.saveProfile(profile.toEntity())) {
            saveIntervalsOf(profile)
            Unit.right()
        } else {
            HeatingProfileNameConflict.left()
        }
    } catch (e: DataAccessException) {
        logger.error("Failed to create heating profile '${profile.name.value}'", e)
        // A returned Left is a normal return: without this the proxy commits the profile and some of its intervals.
        TransactionAspectSupport.currentTransactionStatus().setRollbackOnly()
        HeatingProfileRepositoryError.left()
    }

    // NESTED: a name conflict aborts the transaction, and the savepoint keeps the one of a caller usable.
    @Transactional(propagation = Propagation.NESTED)
    override fun update(profile: HeatingProfile): Either<HeatingProfileUpdateFailure, Unit> = try {
        if (profilesRepository.updateProfile(profile.toEntity())) {
            profilesRepository.deleteIntervalsOf(profile.uuid)
            saveIntervalsOf(profile)
            Unit.right()
        } else {
            HeatingProfileNotFound(profile.uuid).left()
        }
    } catch (_: DuplicateKeyException) {
        TransactionAspectSupport.currentTransactionStatus().setRollbackOnly()
        HeatingProfileNameConflict.left()
    } catch (e: DataAccessException) {
        logger.error("Failed to update heating profile '${profile.uuid}'", e)
        TransactionAspectSupport.currentTransactionStatus().setRollbackOnly()
        HeatingProfileRepositoryError.left()
    }

    override fun delete(profileId: UUID): Either<StoredHeatingProfileDeletionFailure, Unit> = try {
        if (profilesRepository.deleteProfile(profileId)) Unit.right() else HeatingProfileNotFound(profileId).left()
    } catch (_: HeatingProfileInUseException) {
        HeatingProfileInUse.left()
    } catch (e: DataAccessException) {
        logger.error("Failed to delete heating profile '$profileId'", e)
        HeatingProfileRepositoryError.left()
    }

    override fun findAll(): Either<HeatingProfileRepositoryError, Collection<HeatingProfile>> = try {
        val profiles = profilesRepository.findAllProfiles()
        val intervalsByProfile = profilesRepository.findAllIntervals().groupBy { it.profileUuid }
        profiles.map { it.toDomain(intervalsByProfile[it.uuid].orEmpty()) }.right()
    } catch (e: DataAccessException) {
        logger.error("Failed to read the heating profiles", e)
        HeatingProfileRepositoryError.left()
    } catch (e: IllegalArgumentException) {
        logger.error("A stored heating profile violates a domain rule", e)
        HeatingProfileRepositoryError.left()
    }

    private fun saveIntervalsOf(profile: HeatingProfile) = profile.intervals.forEach {
        profilesRepository.saveInterval(
            HeatingProfileIntervalEntity(
                uuid = UUID.randomUUID(),
                profileUuid = profile.uuid,
                startTime = it.startTime,
                endTime = it.endTime,
                temperature = it.temperature.value,
                days = it.days
            )
        )
    }
}

private fun HeatingProfile.toEntity() = HeatingProfileEntity(
    uuid = uuid,
    name = name.value,
    defaultTemperature = defaultTemperature.value
)

/** Throws an [IllegalArgumentException] when the stored values violate a rule of the domain. */
internal fun HeatingProfileEntity.toDomain(intervals: List<HeatingProfileIntervalEntity>) = HeatingProfile(
    uuid = uuid,
    name = HeatingProfileName.of(name),
    defaultTemperature = Temperature.of(defaultTemperature),
    intervals = intervals.map {
        TemperatureInterval(
            temperature = Temperature.of(it.temperature),
            startTime = it.startTime,
            endTime = it.endTime,
            days = it.days
        )
    }.toSet()
)
