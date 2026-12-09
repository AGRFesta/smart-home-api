package org.agrfesta.sh.api.core.application.usecases.heating

import arrow.core.Either
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.SetHeatingStrategyUseCase
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingEvaluationRequester
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingSettingsRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.home.HomeStateRefreshPublisher
import org.agrfesta.sh.api.core.domain.failures.HeatingStrategyStorageFailure
import org.agrfesta.sh.api.core.domain.failures.SetHeatingStrategyFailure
import org.agrfesta.sh.api.core.domain.heating.SharedHeatingStrategy
import org.springframework.stereotype.Service

@Service
class SetHeatingStrategyService(
    private val heatingSettingsRepository: HeatingSettingsRepository,
    private val homeStateRefreshPublisher: HomeStateRefreshPublisher,
    private val heatingEvaluationRequester: HeatingEvaluationRequester
) : SetHeatingStrategyUseCase {

    override fun execute(strategy: SharedHeatingStrategy): Either<SetHeatingStrategyFailure, Unit> =
        heatingSettingsRepository.setStrategy(strategy)
            .mapLeft { HeatingStrategyStorageFailure }
            .onRight {
                homeStateRefreshPublisher.publish()
                heatingEvaluationRequester.request()
            }
}
