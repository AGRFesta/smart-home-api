package org.agrfesta.sh.api.utils

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.left
import arrow.core.right
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.settings.TemperatureSettingsRepository
import org.agrfesta.sh.api.core.domain.areas.AreaTemperatureSetting
import org.agrfesta.sh.api.core.domain.failures.AreaNotFound
import org.agrfesta.sh.api.core.domain.failures.AreaRepositoryError
import org.agrfesta.sh.api.core.domain.failures.HeatingScheduleRepositoryError
import org.agrfesta.sh.api.core.domain.failures.TemperatureSettingCreationFailure
import java.util.UUID

/**
 * In-memory [TemperatureSettingsRepository] for state-based tests: arrange with [givenSetting], assert on
 * [storedSetting]. [TemperatureSettingsRepositoryContract] keeps its outcomes aligned with the JDBC adapter.
 * Like the adapter, the fake holds one setting per area, and [createSetting] replaces it whole. [createSetting]
 * returns [AreaNotFound] when [areas] does not hold the area, as the adapter does on a foreign key violation.
 * [givenReadFails] makes every later lookup return [HeatingScheduleRepositoryError]; [givenWriteFails] makes
 * every later write return [HeatingScheduleRepositoryError] and change nothing.
 */
class FakeTemperatureSettingsRepository(
    private val areas: AreasRepository
) : TemperatureSettingsRepository {
    private val store = linkedMapOf<UUID, AreaTemperatureSetting>()
    private var readFails = false
    private var writeFails = false

    /** Stores each setting as it is, with no check of the area; the schedule keeps its iteration order. */
    fun givenSetting(vararg settings: AreaTemperatureSetting) {
        settings.forEach { store[it.areaId] = it }
    }

    fun givenReadFails() {
        readFails = true
    }

    fun givenWriteFails() {
        writeFails = true
    }

    fun storedSetting(areaId: UUID): AreaTemperatureSetting? = store[areaId]

    override fun existsByAreaId(areaId: UUID): Either<HeatingScheduleRepositoryError, Boolean> =
        if (readFails) HeatingScheduleRepositoryError.left() else (areaId in store).right()

    /** No test of the core calls it, and the contract does not cover it. */
    override fun persistAreaTemperatureSetting(
        setting: AreaTemperatureSetting
    ): Either<TemperatureSettingCreationFailure, Unit> =
        throw NotImplementedError("FakeTemperatureSettingsRepository does not implement persistAreaTemperatureSetting")

    /** A missing area wins over [givenWriteFails], as the foreign key violation does in the adapter. */
    override fun createSetting(setting: AreaTemperatureSetting): Either<TemperatureSettingCreationFailure, Unit> =
        areas.getAreaById(setting.areaId)
            .mapLeft {
                when (it) {
                    is AreaNotFound -> AreaNotFound(missingAreaId = setting.areaId)
                    AreaRepositoryError -> HeatingScheduleRepositoryError
                }
            }
            .flatMap {
                if (writeFails) {
                    HeatingScheduleRepositoryError.left()
                } else {
                    store[setting.areaId] = setting
                    Unit.right()
                }
            }

    override fun findAreaSetting(areaId: UUID): Either<HeatingScheduleRepositoryError, AreaTemperatureSetting?> =
        if (readFails) HeatingScheduleRepositoryError.left() else store[areaId].right()

    override fun deleteAreaSetting(areaId: UUID): Either<HeatingScheduleRepositoryError, Unit> {
        if (writeFails) return HeatingScheduleRepositoryError.left()
        store.remove(areaId)
        return Unit.right()
    }
}
