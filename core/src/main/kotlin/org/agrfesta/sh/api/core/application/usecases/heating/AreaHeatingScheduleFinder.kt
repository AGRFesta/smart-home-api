package org.agrfesta.sh.api.core.application.usecases.heating

import arrow.core.Either
import arrow.core.raise.either
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.AreaHeatingProfilesRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.settings.TemperatureSettingsRepository
import org.agrfesta.sh.api.core.domain.areas.AreaTemperatureSetting
import org.agrfesta.sh.api.core.domain.failures.HeatingScheduleRepositoryError
import org.springframework.stereotype.Service
import java.util.UUID

/** Finds the schedule in use in an area (see `docs/domain/HEATING_PROFILE.md`). */
@Service
class AreaHeatingScheduleFinder(
    private val areaHeatingProfilesRepository: AreaHeatingProfilesRepository,
    private val temperatureSettingsRepository: TemperatureSettingsRepository
) {

    /**
     * @return the schedule of the profile that the area [areaId] follows, otherwise the area's own schedule, or
     * `null` when the area has neither. [HeatingScheduleRepositoryError] when one of the two cannot be read: an
     * unreadable profile never falls back on the own schedule.
     */
    fun findScheduleOf(areaId: UUID): Either<HeatingScheduleRepositoryError, AreaTemperatureSetting?> = either {
        val profile = areaHeatingProfilesRepository.findProfileOf(areaId)
            .mapLeft { HeatingScheduleRepositoryError }
            .bind()
        profile
            ?.let { AreaTemperatureSetting(areaId, it.defaultTemperature, it.intervals) }
            ?: temperatureSettingsRepository.findAreaSetting(areaId).bind()
    }
}
