package org.agrfesta.sh.api.utils

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.DevicesRepository
import org.agrfesta.sh.api.core.domain.devices.Device
import org.agrfesta.sh.api.core.domain.devices.DeviceModel
import org.agrfesta.sh.api.core.domain.devices.DeviceStatus
import org.agrfesta.sh.api.core.domain.devices.Provider
import org.agrfesta.sh.api.core.domain.devices.ProviderDeviceData
import org.agrfesta.sh.api.core.domain.failures.DeviceCreationFailure
import org.agrfesta.sh.api.core.domain.failures.DeviceFetchFailure
import org.agrfesta.sh.api.core.domain.failures.DeviceNotFound
import org.agrfesta.sh.api.core.domain.failures.DeviceRepositoryError
import org.agrfesta.sh.api.core.domain.failures.DeviceUpdateFailure
import org.agrfesta.sh.api.core.domain.failures.GetDevicesFailure
import java.util.UUID

/**
 * In-memory [DevicesRepository] for state-based tests: arrange with [givenDevice], assert on
 * [storedDevice] and [storedDevices]. [DevicesRepositoryContract] keeps its outcomes aligned with the
 * JDBC adapter: [create] of a stored uuid or provider identity returns [DeviceRepositoryError].
 * [givenReadFails] makes every later lookup return [DeviceRepositoryError];
 * [givenCreateFails] makes every later [create] of the given provider data return [DeviceRepositoryError]
 * and store nothing; [givenUpdateFails] makes every later [update] of the given device ids return
 * [DeviceRepositoryError] and change nothing.
 */
class FakeDevicesRepository : DevicesRepository {
    private val store = linkedMapOf<UUID, Device>()
    private val failingCreations = mutableSetOf<ProviderDeviceData>()
    private val failingUpdates = mutableSetOf<UUID>()
    private var readFails = false

    /** Stores [devices] as they are, with no check of the uuid or of the provider identity. */
    fun givenDevice(vararg devices: Device) {
        devices.forEach { store[it.uuid] = it }
    }

    fun givenReadFails() {
        readFails = true
    }

    fun givenCreateFails(vararg devices: ProviderDeviceData) {
        failingCreations += devices
    }

    fun givenUpdateFails(deviceId: UUID, vararg otherDeviceIds: UUID) {
        failingUpdates += deviceId
        failingUpdates += otherDeviceIds
    }

    fun storedDevice(deviceId: UUID): Device? = store[deviceId]

    fun storedDevices(): Collection<Device> = store.values.toList()

    override fun getDeviceById(deviceId: UUID): Either<DeviceFetchFailure, Device> = when {
        readFails -> DeviceRepositoryError.left()
        else -> store[deviceId]?.right() ?: DeviceNotFound(missingDeviceId = deviceId).left()
    }

    /** Returns the devices in insertion order; the port defines no order, so a test must not assert one. */
    override fun getAll(): Either<DeviceRepositoryError, Collection<Device>> =
        if (readFails) DeviceRepositoryError.left() else store.values.toList().right()

    override fun getDevices(
        provider: Provider?,
        status: DeviceStatus?
    ): Either<GetDevicesFailure, Collection<Device>> =
        if (readFails) {
            DeviceRepositoryError.left()
        } else {
            store.values
                .filter { provider == null || it.provider == provider }
                .filter { status == null || it.status == status }
                .right()
        }

    override fun create(
        id: UUID,
        device: ProviderDeviceData,
        initialStatus: DeviceStatus
    ): Either<DeviceCreationFailure, Unit> = when {
        device in failingCreations -> DeviceRepositoryError.left()
        id in store || store.values.any { it.hasProviderIdentityOf(device) } -> DeviceRepositoryError.left()
        else -> store.set(id, Device(uuid = id, providerData = device, status = initialStatus)).right()
    }

    /** The JDBC adapter rejects these conflicts through the primary key and `uq_device_provider_identity`. */
    private fun Device.hasProviderIdentityOf(data: ProviderDeviceData) =
        provider == data.provider && deviceProviderId == data.deviceProviderId

    override fun update(
        deviceId: UUID,
        name: String,
        status: DeviceStatus,
        model: DeviceModel
    ): Either<DeviceUpdateFailure, Unit> {
        val stored = store[deviceId]
        return when {
            deviceId in failingUpdates -> DeviceRepositoryError.left()
            stored == null -> DeviceNotFound(missingDeviceId = deviceId).left()
            else -> store.set(deviceId, stored.copy(name = name, status = status, model = model)).right()
        }
    }
}
