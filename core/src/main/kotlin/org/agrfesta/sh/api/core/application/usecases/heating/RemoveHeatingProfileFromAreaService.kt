package org.agrfesta.sh.api.core.application.usecases.heating

import arrow.core.Either
import arrow.core.flatMap
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.RemoveHeatingProfileFromAreaUseCase
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.AreaHeatingProfilesRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingEvaluationRequester
import org.agrfesta.sh.api.core.application.ports.outbounds.home.HomeStateRefreshPublisher
import org.agrfesta.sh.api.core.domain.failures.AreaFetchFailure
import org.agrfesta.sh.api.core.domain.failures.AreaNotFound
import org.agrfesta.sh.api.core.domain.failures.AreaRepositoryError
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileRemovalFailure
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileRemovalStorageFailure
import org.springframework.stereotype.Service
import java.util.UUID

@Service
class RemoveHeatingProfileFromAreaService(
    private val areasRepository: AreasRepository,
    private val areaHeatingProfilesRepository: AreaHeatingProfilesRepository,
    private val homeStateRefreshPublisher: HomeStateRefreshPublisher,
    private val heatingEvaluationRequester: HeatingEvaluationRequester
) : RemoveHeatingProfileFromAreaUseCase {

    override fun execute(areaId: UUID): Either<HeatingProfileRemovalFailure, Unit> =
        areasRepository.getAreaById(areaId)
            .mapLeft { it.toRemovalFailure() }
            .flatMap {
                areaHeatingProfilesRepository.remove(areaId).mapLeft { HeatingProfileRemovalStorageFailure }
            }
            .onRight {
                homeStateRefreshPublisher.publish()
                heatingEvaluationRequester.request()
            }

    private fun AreaFetchFailure.toRemovalFailure(): HeatingProfileRemovalFailure = when (this) {
        is AreaNotFound -> this
        AreaRepositoryError -> HeatingProfileRemovalStorageFailure
    }
}
