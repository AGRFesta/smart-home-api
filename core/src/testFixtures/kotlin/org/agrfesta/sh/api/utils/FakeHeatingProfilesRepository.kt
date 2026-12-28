package org.agrfesta.sh.api.utils

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingProfilesRepository
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileCreationFailure
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileInUse
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileNameConflict
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileNotFound
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileRepositoryError
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileUpdateFailure
import org.agrfesta.sh.api.core.domain.failures.StoredHeatingProfileDeletionFailure
import org.agrfesta.sh.api.core.domain.heating.HeatingProfile
import java.util.UUID

/**
 * In-memory [HeatingProfilesRepository] for state-based tests: arrange with [givenProfile], assert on
 * [storedProfiles]. [HeatingProfilesRepositoryContract] keeps its outcomes aligned with the JDBC adapter.
 * [givenReadFails] makes every later [findAll] return [HeatingProfileRepositoryError]; [givenUpdateFails] makes
 * every later [update] of a stored profile return [HeatingProfileRepositoryError] and change nothing;
 * [givenDeleteFails] does the same for every later [delete].
 */
class FakeHeatingProfilesRepository : HeatingProfilesRepository {
    private val store = mutableListOf<HeatingProfile>()
    private var readFails = false
    private var updateFails = false
    private var deleteFails = false

    /** Set by [FakeAreaHeatingProfilesRepository], which holds the rows whose foreign key blocks [delete]. */
    internal var isFollowed: (UUID) -> Boolean = { false }

    /** Stores each profile as it is, with no check of the name. */
    fun givenProfile(vararg profiles: HeatingProfile) {
        store += profiles
    }

    fun givenReadFails() {
        readFails = true
    }

    fun givenUpdateFails() {
        updateFails = true
    }

    fun givenDeleteFails() {
        deleteFails = true
    }

    fun storedProfiles(): List<HeatingProfile> = store.toList()

    override fun create(profile: HeatingProfile): Either<HeatingProfileCreationFailure, Unit> {
        if (store.any { it.hasSameNameOf(profile) }) return HeatingProfileNameConflict.left()
        store += profile
        return Unit.right()
    }

    override fun update(profile: HeatingProfile): Either<HeatingProfileUpdateFailure, Unit> {
        val index = store.indexOfFirst { it.uuid == profile.uuid }
        if (index < 0) return HeatingProfileNotFound(profile.uuid).left()
        if (store.any { it.uuid != profile.uuid && it.hasSameNameOf(profile) }) return HeatingProfileNameConflict.left()
        if (updateFails) return HeatingProfileRepositoryError.left()
        store[index] = profile
        return Unit.right()
    }

    override fun delete(profileId: UUID): Either<StoredHeatingProfileDeletionFailure, Unit> = when {
        deleteFails -> HeatingProfileRepositoryError.left()
        isFollowed(profileId) -> HeatingProfileInUse.left()
        store.removeIf { it.uuid == profileId } -> Unit.right()
        else -> HeatingProfileNotFound(profileId).left()
    }

    override fun findAll(): Either<HeatingProfileRepositoryError, Collection<HeatingProfile>> =
        if (readFails) HeatingProfileRepositoryError.left() else storedProfiles().right()

    private fun HeatingProfile.hasSameNameOf(other: HeatingProfile): Boolean =
        name.value.equals(other.name.value, ignoreCase = true)
}
