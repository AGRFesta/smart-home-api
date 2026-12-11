package org.agrfesta.sh.api.core.application.ports.outbounds.settings

import arrow.core.Either
import org.agrfesta.sh.api.core.domain.areas.AreaTemperatureSetting
import org.agrfesta.sh.api.core.domain.failures.HeatingScheduleRepositoryError
import org.agrfesta.sh.api.core.domain.failures.TemperatureSettingCreationFailure
import java.util.UUID

interface TemperatureSettingsRepository {

    /**
     * Creates a new temperature setting for a specified area.
     * If a setting already exists for the area, it is replaced.
     *
     * @param setting The [AreaTemperatureSetting] object containing the area ID, default temperature, and intervals.
     * @return [Either.Right] with [Unit] on success, or [Either.Left] with [TemperatureSettingCreationFailure]
     * if the area does not exist or a persistence error occurs.
     */
    fun createSetting(setting: AreaTemperatureSetting): Either<TemperatureSettingCreationFailure, Unit>

    /**
     * Retrieves the temperature setting for a specific area.
     *
     * @param areaId the unique identifier of the area.
     * @return [Either.Right] with the [AreaTemperatureSetting] if found, or `null` if no setting exists,
     * or [Either.Left] with [HeatingScheduleRepositoryError] if a database error occurs.
     */
    fun findAreaSetting(areaId: UUID): Either<HeatingScheduleRepositoryError, AreaTemperatureSetting?>

    /**
     * Deletes the temperature setting for a specific area.
     *
     * @param areaId the unique identifier of the area.
     * @return [Either.Right] with [Unit] on success,
     * or [Either.Left] with [HeatingScheduleRepositoryError] if a database error occurs.
     */
    fun deleteAreaSetting(areaId: UUID): Either<HeatingScheduleRepositoryError, Unit>
}
