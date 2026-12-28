package org.agrfesta.sh.api.utils

import arrow.core.Either
import arrow.core.left
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.right
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.AreaHeatingProfilesRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingProfilesRepository
import org.agrfesta.sh.api.core.domain.failures.AreaNotFound
import org.agrfesta.sh.api.core.domain.failures.AreaRepositoryError
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileAssignmentFailure
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileNotFound
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileRepositoryError
import org.agrfesta.sh.api.core.domain.heating.HeatingProfile
import java.util.UUID

/**
 * In-memory [AreaHeatingProfilesRepository] for state-based tests: arrange with [givenFollows], assert on
 * [followedProfileId]. [AreaHeatingProfilesRepositoryContract] keeps its outcomes aligned with the JDBC adapter.
 * Like the adapter, the fake holds one profile per area, and [assign] returns [AreaNotFound] or
 * [HeatingProfileNotFound] when [areas] or [profiles] does not hold the row that a foreign key requires.
 * [givenReadFails] makes every later [findProfileOf] return [HeatingProfileRepositoryError]; [givenWriteFails]
 * makes every later write return [HeatingProfileRepositoryError] and change nothing.
 */
class FakeAreaHeatingProfilesRepository(
    private val areas: AreasRepository,
    private val profiles: HeatingProfilesRepository
) : AreaHeatingProfilesRepository {
    private val profileIdsByArea = mutableMapOf<UUID, UUID>()
    private var readFails = false
    private var writeFails = false

    /** Makes the area follow the profile, with no check that either exists. */
    fun givenFollows(areaId: UUID, profileId: UUID) {
        profileIdsByArea[areaId] = profileId
    }

    fun givenReadFails() {
        readFails = true
    }

    fun givenWriteFails() {
        writeFails = true
    }

    fun followedProfileId(areaId: UUID): UUID? = profileIdsByArea[areaId]

    /** A missing area or profile wins over [givenWriteFails], as the foreign key violation does in the adapter. */
    override fun assign(areaId: UUID, profileId: UUID): Either<HeatingProfileAssignmentFailure, Unit> = either {
        areas.getAreaById(areaId)
            .mapLeft {
                when (it) {
                    is AreaNotFound -> it
                    AreaRepositoryError -> HeatingProfileRepositoryError
                }
            }
            .bind()
        ensure(profiles.findAll().bind().any { it.uuid == profileId }) { HeatingProfileNotFound(profileId) }
        ensure(!writeFails) { HeatingProfileRepositoryError }
        profileIdsByArea[areaId] = profileId
    }

    override fun findProfileOf(areaId: UUID): Either<HeatingProfileRepositoryError, HeatingProfile?> =
        if (readFails) {
            HeatingProfileRepositoryError.left()
        } else {
            profiles.findAll().map { all -> all.find { it.uuid == profileIdsByArea[areaId] } }
        }

    override fun remove(areaId: UUID): Either<HeatingProfileRepositoryError, Unit> {
        if (writeFails) return HeatingProfileRepositoryError.left()
        profileIdsByArea.remove(areaId)
        return Unit.right()
    }
}
