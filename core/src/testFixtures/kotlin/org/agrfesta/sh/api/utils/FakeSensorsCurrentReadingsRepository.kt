package org.agrfesta.sh.api.utils

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import org.agrfesta.sh.api.core.application.ports.outbounds.sensors.SensorsCurrentReadingsRepository
import org.agrfesta.sh.api.core.domain.commons.ThermoHygroData
import org.agrfesta.sh.api.core.domain.devices.DeviceProviderIdentity
import org.agrfesta.sh.api.core.domain.devices.Provider
import org.agrfesta.sh.api.core.domain.failures.ReadingsLookupError
import org.agrfesta.sh.api.core.domain.failures.ReadingsLookupFailure
import org.agrfesta.sh.api.core.domain.failures.SensorReadingsSaveError
import org.agrfesta.sh.api.core.domain.failures.SensorReadingsSaveFailure

/**
 * In-memory [SensorsCurrentReadingsRepository] for state-based tests: arrange with [givenReadings], assert
 * on [storedReadings]. The readings are keyed by the provider identity of the sensor, as the cache adapter
 * keys them, and never expire. [SensorsCurrentReadingsRepositoryContract] keeps its outcomes aligned with
 * the cache adapter.
 * [givenLookupFails] makes every later [findBy] of that sensor return [ReadingsLookupError];
 * [givenSaveFails] makes every later [save] of that sensor return [SensorReadingsSaveError] and store nothing.
 * [saveAttempts] counts the [save] calls for a sensor, failed ones included.
 */
class FakeSensorsCurrentReadingsRepository : SensorsCurrentReadingsRepository {
    private val store = mutableMapOf<Pair<Provider, String>, ThermoHygroData>()
    private val failingLookups = mutableSetOf<Pair<Provider, String>>()
    private val failingSaves = mutableSetOf<Pair<Provider, String>>()
    private val saves = mutableListOf<Pair<Provider, String>>()

    fun givenReadings(sensor: DeviceProviderIdentity, data: ThermoHygroData) {
        store[sensor.key()] = data
    }

    fun givenLookupFails(sensor: DeviceProviderIdentity) {
        failingLookups += sensor.key()
    }

    fun givenSaveFails(sensor: DeviceProviderIdentity) {
        failingSaves += sensor.key()
    }

    fun storedReadings(sensor: DeviceProviderIdentity): ThermoHygroData? = store[sensor.key()]

    fun saveAttempts(sensor: DeviceProviderIdentity): Int = saves.count { it == sensor.key() }

    /** True when no readings of any sensor are stored. */
    fun isEmpty(): Boolean = store.isEmpty()

    override fun findBy(sensor: DeviceProviderIdentity): Either<ReadingsLookupFailure, ThermoHygroData?> =
        if (sensor.key() in failingLookups) {
            ReadingsLookupError(IllegalStateException("readings lookup failure")).left()
        } else {
            store[sensor.key()].right()
        }

    override fun save(sensor: DeviceProviderIdentity, data: ThermoHygroData): Either<SensorReadingsSaveFailure, Unit> {
        saves += sensor.key()
        return if (sensor.key() in failingSaves) {
            SensorReadingsSaveError(IllegalStateException("readings save failure")).left()
        } else {
            store.set(sensor.key(), data).right()
        }
    }

    private fun DeviceProviderIdentity.key() = provider to deviceProviderId
}
