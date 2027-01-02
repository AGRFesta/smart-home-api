package org.agrfesta.sh.api.utils

import arrow.core.Either
import arrow.core.left
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.right
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.AreaHeatingProfilesRepository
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
 * It also makes [profiles] reject the deletion of a profile that a stored area follows.
 * [givenReadFails] makes every later read return [HeatingProfileRepositoryError]; [givenWriteFails]
 * makes every later write return [HeatingProfileRepositoryError] and change nothing.
 */
class FakeAreaHeatingProfilesRepository(
    private val areas: AreasRepository = FakeAreasRepository(),
    private val profiles: FakeHeatingProfilesRepository = FakeHeatingProfilesRepository()
) : AreaHeatingProfilesRepository {
    private val profileIdsByArea = mutableMapOf<UUID, UUID>()
    private var readFails = false
    private var writeFails = false

    init {
        // A deleted area follows no profile: in the database its row goes away with it.
        profiles.isFollowed = { profileId ->
            profileIdsByArea.any { (areaId, followedId) ->
                followedId == profileId && areas.getAreaById(areaId).leftOrNull() !is AreaNotFound
            }
        }
    }

    /** Makes the area follow the profile, with no check that either exists. */
    fun givenFollows(areaId: UUID, profileId: UUID) {
        profileIdsByArea[areaId] = profileId
    }

    /** Stores [profile] and makes the area follow it, with no check that the area exists. */
    fun givenFollows(areaId: UUID, profile: HeatingProfile) {
        profiles.givenProfile(profile)
        givenFollows(areaId, profile.uuid)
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

    override fun findNamesOfAreasFollowing(
        profileId: UUID
    ): Either<HeatingProfileRepositoryError, Collection<String>> =
        if (readFails) {
            HeatingProfileRepositoryError.left()
        } else {
            areas.getAll()
                .mapLeft { HeatingProfileRepositoryError }
                .map { all -> all.filter { profileIdsByArea[it.uuid] == profileId }.map { it.name } }
        }

    override fun remove(areaId: UUID): Either<HeatingProfileRepositoryError, Unit> {
        if (writeFails) return HeatingProfileRepositoryError.left()
        profileIdsByArea.remove(areaId)
        return Unit.right()
    }
}
