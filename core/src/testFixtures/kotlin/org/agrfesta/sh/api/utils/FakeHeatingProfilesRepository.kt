package org.agrfesta.sh.api.utils

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingProfilesRepository
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileCreationFailure
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileNameConflict
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileRepositoryError
import org.agrfesta.sh.api.core.domain.heating.HeatingProfile

/**
 * In-memory [HeatingProfilesRepository] for state-based tests: arrange with [givenProfile], assert on
 * [storedProfiles]. [HeatingProfilesRepositoryContract] keeps its outcomes aligned with the JDBC adapter.
 * [givenReadFails] makes every later [findAll] return [HeatingProfileRepositoryError].
 */
class FakeHeatingProfilesRepository : HeatingProfilesRepository {
    private val store = mutableListOf<HeatingProfile>()
    private var readFails = false

    /** Stores each profile as it is, with no check of the name. */
    fun givenProfile(vararg profiles: HeatingProfile) {
        store += profiles
    }

    fun givenReadFails() {
        readFails = true
    }

    fun storedProfiles(): List<HeatingProfile> = store.toList()

    override fun create(profile: HeatingProfile): Either<HeatingProfileCreationFailure, Unit> {
        if (store.any { it.name.value.equals(profile.name.value, ignoreCase = true) }) {
            return HeatingProfileNameConflict.left()
        }
        store += profile
        return Unit.right()
    }

    override fun findAll(): Either<HeatingProfileRepositoryError, Collection<HeatingProfile>> =
        if (readFails) HeatingProfileRepositoryError.left() else storedProfiles().right()
}
