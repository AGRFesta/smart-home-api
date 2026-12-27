package org.agrfesta.sh.api.core.application.usecases.heating

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.left
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.ReplaceHeatingScheduleUseCase
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingEvaluationRequester
import org.agrfesta.sh.api.core.application.ports.outbounds.home.HomeStateRefreshPublisher
import org.agrfesta.sh.api.core.application.ports.outbounds.settings.TemperatureSettingsRepository
import org.agrfesta.sh.api.core.application.readmodels.areas.HeatingScheduleView
import org.agrfesta.sh.api.core.domain.areas.AreaTemperatureSetting
import org.agrfesta.sh.api.core.domain.areas.SCHEDULE_TEMPERATURE_RANGE
import org.agrfesta.sh.api.core.domain.areas.TemperatureInterval
import org.agrfesta.sh.api.core.domain.areas.hasOverlap
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.failures.AreaFetchFailure
import org.agrfesta.sh.api.core.domain.failures.AreaNotFound
import org.agrfesta.sh.api.core.domain.failures.AreaRepositoryError
import org.agrfesta.sh.api.core.domain.failures.HeatingScheduleRepositoryError
import org.agrfesta.sh.api.core.domain.failures.OverlappingIntervals
import org.agrfesta.sh.api.core.domain.failures.ScheduleTemperatureOutOfRange
import org.agrfesta.sh.api.core.domain.failures.TemperatureSettingCreationFailure
import org.springframework.stereotype.Service
import java.util.UUID

@Service
class ReplaceHeatingScheduleService(
    private val areasRepository: AreasRepository,
    private val temperatureSettingsRepository: TemperatureSettingsRepository,
    private val homeStateRefreshPublisher: HomeStateRefreshPublisher,
    private val heatingEvaluationRequester: HeatingEvaluationRequester
) : ReplaceHeatingScheduleUseCase {

    override fun execute(
        areaId: UUID,
        defaultTemperature: Temperature,
        intervals: Collection<TemperatureInterval>
    ): Either<TemperatureSettingCreationFailure, HeatingScheduleView> {
        if (defaultTemperature !in SCHEDULE_TEMPERATURE_RANGE) {
            return ScheduleTemperatureOutOfRange(defaultTemperature).left()
        }
        if (intervals.hasOverlap()) return OverlappingIntervals.left()

        return areasRepository.getAreaById(areaId)
            .mapLeft { it.toCreationFailure() }
            .flatMap { _ ->
                temperatureSettingsRepository.createSetting(
                    AreaTemperatureSetting(
                        areaId = areaId,
                        defaultTemperature = defaultTemperature,
                        temperatureSchedule = intervals.toSet()
                    )
                )
            }
            .map {
                HeatingScheduleView.from(
                    defaultTemperature = defaultTemperature,
                    intervals = intervals
                )
            }
            .onRight {
                homeStateRefreshPublisher.publish()
                heatingEvaluationRequester.request()
            }
    }

    private fun AreaFetchFailure.toCreationFailure(): TemperatureSettingCreationFailure = when (this) {
        is AreaNotFound -> this
        AreaRepositoryError -> HeatingScheduleRepositoryError
    }
}
