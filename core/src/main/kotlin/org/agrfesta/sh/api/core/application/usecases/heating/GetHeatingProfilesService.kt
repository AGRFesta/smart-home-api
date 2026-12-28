package org.agrfesta.sh.api.core.application.usecases.heating

import arrow.core.Either
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.GetHeatingProfilesUseCase
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingProfilesRepository
import org.agrfesta.sh.api.core.application.readmodels.heating.HeatingProfileView
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileRetrievalFailure
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileRetrievalStorageFailure
import org.springframework.stereotype.Service

@Service
class GetHeatingProfilesService(
    private val profilesRepository: HeatingProfilesRepository
) : GetHeatingProfilesUseCase {

    override fun execute(): Either<HeatingProfileRetrievalFailure, List<HeatingProfileView>> =
        profilesRepository.findAll()
            .mapLeft { HeatingProfileRetrievalStorageFailure }
            .map { profiles ->
                profiles
                    .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name.value })
                    .map(HeatingProfileView::from)
            }
}
