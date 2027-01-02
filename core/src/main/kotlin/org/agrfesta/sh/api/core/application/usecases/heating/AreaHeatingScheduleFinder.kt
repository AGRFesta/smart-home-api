package org.agrfesta.sh.api.core.application.usecases.heating

import arrow.core.Either
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.AreaHeatingProfilesRepository
import org.agrfesta.sh.api.core.domain.areas.AreaTemperatureSetting
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileRepositoryError
import org.springframework.stereotype.Service
import java.util.UUID

/** Finds the schedule in use in an area (see `docs/domain/HEATING_PROFILE.md`). */
@Service
class AreaHeatingScheduleFinder(
    private val areaHeatingProfilesRepository: AreaHeatingProfilesRepository
) {

    /**
     * @return the schedule of the profile that the area [areaId] follows, or `null` when the area follows none.
     * [HeatingProfileRepositoryError] when the profile cannot be read.
     */
    fun findScheduleOf(areaId: UUID): Either<HeatingProfileRepositoryError, AreaTemperatureSetting?> =
        areaHeatingProfilesRepository.findProfileOf(areaId).map { profile ->
            profile?.let { AreaTemperatureSetting(areaId, it.defaultTemperature, it.intervals) }
        }
}
