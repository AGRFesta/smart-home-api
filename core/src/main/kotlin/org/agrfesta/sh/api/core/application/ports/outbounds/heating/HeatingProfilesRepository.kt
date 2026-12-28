package org.agrfesta.sh.api.core.application.ports.outbounds.heating

import arrow.core.Either
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileCreationFailure
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileNameConflict
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileNotFound
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileRepositoryError
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileUpdateFailure
import org.agrfesta.sh.api.core.domain.heating.HeatingProfile

interface HeatingProfilesRepository {

    /**
     * Stores [profile] with its intervals, all or nothing.
     *
     * @return [Either.Left] with [HeatingProfileNameConflict] if a stored profile has the same name,
     * ignoring case, or with [HeatingProfileRepositoryError] if a persistence error occurs.
     */
    fun create(profile: HeatingProfile): Either<HeatingProfileCreationFailure, Unit>

    /**
     * Replaces the name, the default temperature and the intervals of the stored profile that has the id of
     * [profile], all or nothing.
     *
     * @return [Either.Left] with [HeatingProfileNotFound] if no stored profile has that id, with
     * [HeatingProfileNameConflict] if another stored profile has the same name, ignoring case, or with
     * [HeatingProfileRepositoryError] if a persistence error occurs.
     */
    fun update(profile: HeatingProfile): Either<HeatingProfileUpdateFailure, Unit>

    /**
     * Retrieves every stored profile, in no particular order.
     *
     * @return [Either.Left] with [HeatingProfileRepositoryError] if a persistence error occurs or a stored
     * profile violates a rule of the domain.
     */
    fun findAll(): Either<HeatingProfileRepositoryError, Collection<HeatingProfile>>
}
