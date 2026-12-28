package org.agrfesta.sh.api.core.application.usecases.heating

import arrow.core.Either
import arrow.core.left
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.CreateHeatingProfileUseCase
import org.agrfesta.sh.api.core.application.ports.outbounds.RandomGenerator
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingProfilesRepository
import org.agrfesta.sh.api.core.application.readmodels.heating.HeatingProfileView
import org.agrfesta.sh.api.core.domain.areas.SCHEDULE_TEMPERATURE_RANGE
import org.agrfesta.sh.api.core.domain.areas.TemperatureInterval
import org.agrfesta.sh.api.core.domain.areas.hasOverlap
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileCreationFailure
import org.agrfesta.sh.api.core.domain.failures.OverlappingIntervals
import org.agrfesta.sh.api.core.domain.failures.ScheduleTemperatureOutOfRange
import org.agrfesta.sh.api.core.domain.heating.HeatingProfile
import org.agrfesta.sh.api.core.domain.heating.HeatingProfileName
import org.springframework.stereotype.Service

@Service
class CreateHeatingProfileService(
    private val profilesRepository: HeatingProfilesRepository,
    private val randomGenerator: RandomGenerator
) : CreateHeatingProfileUseCase {

    override fun execute(
        name: HeatingProfileName,
        defaultTemperature: Temperature,
        intervals: Collection<TemperatureInterval>
    ): Either<HeatingProfileCreationFailure, HeatingProfileView> {
        if (defaultTemperature !in SCHEDULE_TEMPERATURE_RANGE) {
            return ScheduleTemperatureOutOfRange(defaultTemperature).left()
        }
        if (intervals.hasOverlap()) return OverlappingIntervals.left()

        val profile = HeatingProfile(randomGenerator.uuid(), name, defaultTemperature, intervals.toSet())
        return profilesRepository.create(profile).map { HeatingProfileView.from(profile) }
    }
}
