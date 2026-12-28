package org.agrfesta.sh.api.core.application.usecases.heating

import arrow.core.Either
import arrow.core.flatMap
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.GetAreaHeatingProfileUseCase
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.AreaHeatingProfilesRepository
import org.agrfesta.sh.api.core.domain.failures.AreaFetchFailure
import org.agrfesta.sh.api.core.domain.failures.AreaHeatingProfileRetrievalFailure
import org.agrfesta.sh.api.core.domain.failures.AreaHeatingProfileRetrievalStorageFailure
import org.agrfesta.sh.api.core.domain.failures.AreaNotFound
import org.agrfesta.sh.api.core.domain.failures.AreaRepositoryError
import org.springframework.stereotype.Service
import java.util.UUID

@Service
class GetAreaHeatingProfileService(
    private val areasRepository: AreasRepository,
    private val areaHeatingProfilesRepository: AreaHeatingProfilesRepository
) : GetAreaHeatingProfileUseCase {

    override fun execute(areaId: UUID): Either<AreaHeatingProfileRetrievalFailure, UUID?> =
        areasRepository.getAreaById(areaId)
            .mapLeft { it.toRetrievalFailure() }
            .flatMap {
                areaHeatingProfilesRepository.findProfileOf(areaId)
                    .mapLeft { AreaHeatingProfileRetrievalStorageFailure }
            }
            .map { it?.uuid }

    private fun AreaFetchFailure.toRetrievalFailure(): AreaHeatingProfileRetrievalFailure = when (this) {
        is AreaNotFound -> this
        AreaRepositoryError -> AreaHeatingProfileRetrievalStorageFailure
    }
}
