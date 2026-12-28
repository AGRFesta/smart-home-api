package org.agrfesta.sh.api.core.application.usecases.heating

import arrow.core.Either
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.DeleteHeatingProfileUseCase
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.AreaHeatingProfilesRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingProfilesRepository
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileDeletionFailure
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileDeletionStorageFailure
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileFollowedByAreas
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileInUse
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileNotFound
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileRepositoryError
import org.springframework.stereotype.Service
import java.util.UUID

@Service
class DeleteHeatingProfileService(
    private val profilesRepository: HeatingProfilesRepository,
    private val areaHeatingProfilesRepository: AreaHeatingProfilesRepository
) : DeleteHeatingProfileUseCase {

    override fun execute(profileId: UUID): Either<HeatingProfileDeletionFailure, Unit> =
        profilesRepository.delete(profileId).mapLeft { failure ->
            when (failure) {
                is HeatingProfileNotFound -> failure
                HeatingProfileInUse -> followedByAreas(profileId)
                HeatingProfileRepositoryError -> HeatingProfileDeletionStorageFailure
            }
        }

    private fun followedByAreas(profileId: UUID): HeatingProfileDeletionFailure =
        areaHeatingProfilesRepository.findNamesOfAreasFollowing(profileId).fold(
            { HeatingProfileDeletionStorageFailure },
            { names -> HeatingProfileFollowedByAreas(names.sortedWith(String.CASE_INSENSITIVE_ORDER)) }
        )
}
