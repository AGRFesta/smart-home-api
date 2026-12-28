package org.agrfesta.sh.api.core.domain.heating

import org.agrfesta.sh.api.core.domain.areas.SCHEDULE_TEMPERATURE_RANGE
import org.agrfesta.sh.api.core.domain.areas.TemperatureInterval
import org.agrfesta.sh.api.core.domain.areas.requireScheduleTemperature
import org.agrfesta.sh.api.core.domain.commons.Temperature
import java.util.UUID

/**
 * A heating schedule with a name, which belongs to no area (see `docs/domain/HEATING_PROFILE.md`).
 *
 * @property defaultTemperature The temperature to maintain when no interval is active, within
 *   [SCHEDULE_TEMPERATURE_RANGE].
 */
data class HeatingProfile(
    val uuid: UUID,
    val name: HeatingProfileName,
    val defaultTemperature: Temperature,
    val intervals: Set<TemperatureInterval>
) {
    init {
        requireScheduleTemperature(defaultTemperature)
    }
}
