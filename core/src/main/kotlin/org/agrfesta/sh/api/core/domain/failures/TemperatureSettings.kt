package org.agrfesta.sh.api.core.domain.failures

import org.agrfesta.sh.api.core.domain.commons.Temperature

data object OverlappingIntervals : HeatingProfileCreationFailure, HeatingProfileUpdateFailure

/** [temperature] is outside the limits of a heating schedule (see `docs/domain/HEATING_SCHEDULE.md`). */
data class ScheduleTemperatureOutOfRange(
    val temperature: Temperature
) : HeatingProfileCreationFailure, HeatingProfileUpdateFailure

sealed interface TemperatureSettingRetrievalFailure

/** The area or its heating schedule could not be read from storage. */
data object HeatingScheduleRetrievalStorageFailure : TemperatureSettingRetrievalFailure
