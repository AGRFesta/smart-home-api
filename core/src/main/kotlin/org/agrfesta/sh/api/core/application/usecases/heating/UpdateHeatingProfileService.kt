package org.agrfesta.sh.api.core.application.usecases.heating

import arrow.core.Either
import arrow.core.left
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.UpdateHeatingProfileUseCase
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingEvaluationRequester
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingProfilesRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.home.HomeStateRefreshPublisher
import org.agrfesta.sh.api.core.application.readmodels.heating.HeatingProfileView
import org.agrfesta.sh.api.core.domain.areas.SCHEDULE_TEMPERATURE_RANGE
import org.agrfesta.sh.api.core.domain.areas.TemperatureInterval
import org.agrfesta.sh.api.core.domain.areas.hasOverlap
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileUpdateFailure
import org.agrfesta.sh.api.core.domain.failures.OverlappingIntervals
import org.agrfesta.sh.api.core.domain.failures.ScheduleTemperatureOutOfRange
import org.agrfesta.sh.api.core.domain.heating.HeatingProfile
import org.agrfesta.sh.api.core.domain.heating.HeatingProfileName
import org.springframework.stereotype.Service
import java.util.UUID

@Service
class UpdateHeatingProfileService(
    private val profilesRepository: HeatingProfilesRepository,
    private val homeStateRefreshPublisher: HomeStateRefreshPublisher,
    private val heatingEvaluationRequester: HeatingEvaluationRequester
) : UpdateHeatingProfileUseCase {

    override fun execute(
        profileId: UUID,
        name: HeatingProfileName,
        defaultTemperature: Temperature,
        intervals: Collection<TemperatureInterval>
    ): Either<HeatingProfileUpdateFailure, HeatingProfileView> {
        if (defaultTemperature !in SCHEDULE_TEMPERATURE_RANGE) {
            return ScheduleTemperatureOutOfRange(defaultTemperature).left()
        }
        if (intervals.hasOverlap()) return OverlappingIntervals.left()

        val profile = HeatingProfile(profileId, name, defaultTemperature, intervals.toSet())
        return profilesRepository.update(profile)
            .map { HeatingProfileView.from(profile) }
            .onRight {
                homeStateRefreshPublisher.publish()
                heatingEvaluationRequester.request()
            }
    }
}
