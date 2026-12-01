package org.agrfesta.sh.api.utils

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.DeviceBatteryRepository
import org.agrfesta.sh.api.core.domain.devices.DeviceProviderIdentity
import org.agrfesta.sh.api.core.domain.devices.Provider
import org.agrfesta.sh.api.core.domain.failures.BatteryLookupError
import org.agrfesta.sh.api.core.domain.failures.BatteryLookupFailure
import org.agrfesta.sh.api.core.domain.failures.BatterySaveError
import org.agrfesta.sh.api.core.domain.failures.BatterySaveFailure

/**
 * In-memory [DeviceBatteryRepository] for state-based tests: arrange with [givenBatteryLevel], assert on
 * [storedBatteryLevel]. A level is keyed by the provider identity of the device, as the cache adapter
 * keys it, and never expires. [DeviceBatteryRepositoryContract] keeps its outcomes aligned with the cache
 * adapter.
 * [givenLookupFails] makes every later [findBy] of that device return [BatteryLookupError];
 * [givenSaveFails] makes every later [save] of that device return [BatterySaveError] and store nothing.
 * [saveAttempts] counts the [save] calls for a device, failed ones included.
 */
class FakeDeviceBatteryRepository : DeviceBatteryRepository {
    private val store = mutableMapOf<Pair<Provider, String>, Int>()
    private val failingLookups = mutableSetOf<Pair<Provider, String>>()
    private val failingSaves = mutableSetOf<Pair<Provider, String>>()
    private val saves = mutableListOf<Pair<Provider, String>>()

    fun givenBatteryLevel(device: DeviceProviderIdentity, batteryLevel: Int) {
        store[device.key()] = batteryLevel
    }

    fun givenLookupFails(device: DeviceProviderIdentity) {
        failingLookups += device.key()
    }

    fun givenSaveFails(device: DeviceProviderIdentity) {
        failingSaves += device.key()
    }

    fun storedBatteryLevel(device: DeviceProviderIdentity): Int? = store[device.key()]

    fun saveAttempts(device: DeviceProviderIdentity): Int = saves.count { it == device.key() }

    override fun findBy(device: DeviceProviderIdentity): Either<BatteryLookupFailure, Int?> =
        if (device.key() in failingLookups) {
            BatteryLookupError(IllegalStateException("battery lookup failure")).left()
        } else {
            store[device.key()].right()
        }

    override fun save(device: DeviceProviderIdentity, batteryLevel: Int): Either<BatterySaveFailure, Unit> {
        saves += device.key()
        return if (device.key() in failingSaves) {
            BatterySaveError(IllegalStateException("battery save failure")).left()
        } else {
            store.set(device.key(), batteryLevel).right()
        }
    }

    private fun DeviceProviderIdentity.key() = provider to deviceProviderId
}
