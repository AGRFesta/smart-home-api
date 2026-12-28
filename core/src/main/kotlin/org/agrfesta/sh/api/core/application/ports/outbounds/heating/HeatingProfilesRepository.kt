package org.agrfesta.sh.api.core.application.ports.outbounds.heating

import arrow.core.Either
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileCreationFailure
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileNameConflict
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileRepositoryError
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
     * Retrieves every stored profile, in no particular order.
     *
     * @return [Either.Left] with [HeatingProfileRepositoryError] if a persistence error occurs or a stored
     * profile violates a rule of the domain.
     */
    fun findAll(): Either<HeatingProfileRepositoryError, Collection<HeatingProfile>>
}
