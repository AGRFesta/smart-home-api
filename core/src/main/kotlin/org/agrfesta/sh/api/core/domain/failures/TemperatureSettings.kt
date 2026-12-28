package org.agrfesta.sh.api.core.domain.failures

import org.agrfesta.sh.api.core.domain.commons.Temperature

sealed interface TemperatureSettingCreationFailure

data object OverlappingIntervals :
    TemperatureSettingCreationFailure,
    HeatingProfileCreationFailure,
    HeatingProfileUpdateFailure

/** [temperature] is outside the limits of a heating schedule (see `docs/domain/HEATING_SCHEDULE.md`). */
data class ScheduleTemperatureOutOfRange(
    val temperature: Temperature
) : TemperatureSettingCreationFailure, HeatingProfileCreationFailure, HeatingProfileUpdateFailure

sealed interface TemperatureSettingDeletionFailure

sealed interface TemperatureSettingRetrievalFailure

/** The area or its heating schedule could not be read from storage. */
data object HeatingScheduleRetrievalStorageFailure : TemperatureSettingRetrievalFailure

/** The area could not be read from storage, or its heating schedule could not be deleted. */
data object HeatingScheduleDeletionStorageFailure : TemperatureSettingDeletionFailure

data object HeatingScheduleRepositoryError : TemperatureSettingCreationFailure
