package org.agrfesta.sh.api.core.application.ports.outbounds.heating

import arrow.core.Either
import org.agrfesta.sh.api.core.domain.failures.AreaNotFound
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileAssignmentFailure
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileNotFound
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileRepositoryError
import org.agrfesta.sh.api.core.domain.heating.HeatingProfile
import java.util.UUID

/** The heating profile that each area follows, at most one per area. */
interface AreaHeatingProfilesRepository {

    /**
     * Makes the area [areaId] follow the profile [profileId], in place of the profile it follows, if any.
     *
     * @return [Either.Left] with [AreaNotFound] if the area does not exist, with
     * [HeatingProfileNotFound] if the profile does not exist, or with [HeatingProfileRepositoryError] if a
     * persistence error occurs.
     */
    fun assign(areaId: UUID, profileId: UUID): Either<HeatingProfileAssignmentFailure, Unit>

    /**
     * Retrieves the profile that the area [areaId] follows, or `null` if it follows none.
     *
     * @return [Either.Left] with [HeatingProfileRepositoryError] if a persistence error occurs or the stored
     * profile violates a rule of the domain.
     */
    fun findProfileOf(areaId: UUID): Either<HeatingProfileRepositoryError, HeatingProfile?>

    /**
     * Retrieves the names of the areas that follow the profile [profileId], in no particular order.
     *
     * @return [Either.Left] with [HeatingProfileRepositoryError] if a persistence error occurs.
     */
    fun findNamesOfAreasFollowing(profileId: UUID): Either<HeatingProfileRepositoryError, Collection<String>>

    /**
     * Makes the area [areaId] follow no profile. Succeeds when the area follows none already.
     *
     * @return [Either.Left] with [HeatingProfileRepositoryError] if a persistence error occurs.
     */
    fun remove(areaId: UUID): Either<HeatingProfileRepositoryError, Unit>
}
