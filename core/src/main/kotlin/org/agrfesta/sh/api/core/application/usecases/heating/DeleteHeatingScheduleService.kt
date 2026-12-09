package org.agrfesta.sh.api.core.application.usecases.heating

import arrow.core.Either
import arrow.core.flatMap
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.DeleteHeatingScheduleUseCase
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingEvaluationRequester
import org.agrfesta.sh.api.core.application.ports.outbounds.home.HomeStateRefreshPublisher
import org.agrfesta.sh.api.core.application.ports.outbounds.settings.TemperatureSettingsRepository
import org.agrfesta.sh.api.core.domain.failures.AreaFetchFailure
import org.agrfesta.sh.api.core.domain.failures.AreaNotFound
import org.agrfesta.sh.api.core.domain.failures.AreaRepositoryError
import org.agrfesta.sh.api.core.domain.failures.HeatingScheduleDeletionStorageFailure
import org.agrfesta.sh.api.core.domain.failures.TemperatureSettingDeletionFailure
import org.springframework.stereotype.Service
import java.util.UUID

@Service
class DeleteHeatingScheduleService(
    private val areasRepository: AreasRepository,
    private val temperatureSettingsRepository: TemperatureSettingsRepository,
    private val homeStateRefreshPublisher: HomeStateRefreshPublisher,
    private val heatingEvaluationRequester: HeatingEvaluationRequester
) : DeleteHeatingScheduleUseCase {

    override fun execute(areaId: UUID): Either<TemperatureSettingDeletionFailure, Unit> =
        areasRepository.getAreaById(areaId)
            .mapLeft { it.toDeletionFailure() }
            .flatMap { _ ->
                temperatureSettingsRepository.deleteAreaSetting(areaId)
                    .mapLeft { HeatingScheduleDeletionStorageFailure }
            }
            .onRight {
                homeStateRefreshPublisher.publish()
                heatingEvaluationRequester.request()
            }

    private fun AreaFetchFailure.toDeletionFailure(): TemperatureSettingDeletionFailure = when (this) {
        is AreaNotFound -> this
        AreaRepositoryError -> HeatingScheduleDeletionStorageFailure
    }
}
