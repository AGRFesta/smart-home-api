package org.agrfesta.sh.api.core.application.ports.outbounds.devices

import org.agrfesta.sh.api.core.domain.devices.Device
import org.agrfesta.sh.api.core.domain.devices.Provider

/** Builds the live [DeviceDriver] of a persisted device of [provider]. */
interface ProviderDevicesFactory {
    val provider: Provider

    /**
     * ❗️ Never throws: a record with a model the factory does not recognise yields a driver without
     * capabilities. The heating builds the drivers of every device in one loop, so one exception
     * leaves every heater without its command.
     */
    fun createDevice(record: Device): DeviceDriver
}
