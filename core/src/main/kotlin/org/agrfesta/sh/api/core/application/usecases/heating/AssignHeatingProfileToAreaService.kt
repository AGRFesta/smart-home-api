package org.agrfesta.sh.api.core.application.usecases.heating

import arrow.core.Either
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.AssignHeatingProfileToAreaUseCase
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.AreaHeatingProfilesRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingEvaluationRequester
import org.agrfesta.sh.api.core.application.ports.outbounds.home.HomeStateRefreshPublisher
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileAssignmentFailure
import org.springframework.stereotype.Service
import java.util.UUID

@Service
class AssignHeatingProfileToAreaService(
    private val areaHeatingProfilesRepository: AreaHeatingProfilesRepository,
    private val homeStateRefreshPublisher: HomeStateRefreshPublisher,
    private val heatingEvaluationRequester: HeatingEvaluationRequester
) : AssignHeatingProfileToAreaUseCase {

    override fun execute(areaId: UUID, profileId: UUID): Either<HeatingProfileAssignmentFailure, Unit> =
        areaHeatingProfilesRepository.assign(areaId, profileId)
            .onRight {
                homeStateRefreshPublisher.publish()
                heatingEvaluationRequester.request()
            }
}
