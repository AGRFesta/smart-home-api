package org.agrfesta.sh.api.utils

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.DevicesRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.sensors.SensorsHistoryDataRepository
import org.agrfesta.sh.api.core.domain.commons.RelativeHumidity
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.devices.SensorDataType
import org.agrfesta.sh.api.core.domain.devices.SensorDataType.HUMIDITY
import org.agrfesta.sh.api.core.domain.devices.SensorDataType.TEMPERATURE
import org.agrfesta.sh.api.core.domain.devices.SensorHistoryData
import org.agrfesta.sh.api.core.domain.failures.DeviceNotFound
import org.agrfesta.sh.api.core.domain.failures.SensorHistoryRepositoryError
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

/**
 * In-memory [SensorsHistoryDataRepository] for state-based tests: assert on [storedHistory].
 * [SensorsHistoryDataRepositoryContract] keeps its outcomes aligned with the JDBC adapter: [findBySensor]
 * returns the readings ordered by time, and a write returns [SensorHistoryRepositoryError] when [devices]
 * returns [DeviceNotFound] for the sensor, as the adapter does on a foreign key violation. A failed read of
 * [devices] does not affect the write, as a failed device read does not affect the adapter's insert.
 * [givenPersistFails] makes every later write of that data type return [SensorHistoryRepositoryError] and
 * store nothing.
 */
class FakeSensorsHistoryDataRepository(
    private val devices: DevicesRepository
) : SensorsHistoryDataRepository {
    private val store = mutableMapOf<UUID, MutableList<SensorHistoryData>>()
    private val failingTypes = mutableSetOf<SensorDataType>()

    fun givenPersistFails(type: SensorDataType) {
        failingTypes += type
    }

    /** The readings of the sensor in insertion order. */
    fun storedHistory(sensorUuid: UUID): List<SensorHistoryData> = store[sensorUuid].orEmpty().toList()

    /** True when no reading of any sensor is stored. */
    fun isEmpty(): Boolean = store.values.all { it.isEmpty() }

    override fun persistTemperature(
        sensorUuid: UUID,
        time: Instant,
        temperature: Temperature
    ): Either<SensorHistoryRepositoryError, Unit> = persist(sensorUuid, time, TEMPERATURE, temperature.value)

    override fun persistHumidity(
        sensorUuid: UUID,
        time: Instant,
        relativeHumidity: RelativeHumidity
    ): Either<SensorHistoryRepositoryError, Unit> = persist(sensorUuid, time, HUMIDITY, relativeHumidity.value)

    override fun findBySensor(sensorUuid: UUID): Either<SensorHistoryRepositoryError, Collection<SensorHistoryData>> =
        store[sensorUuid].orEmpty().sortedBy { it.time }.right()

    private fun persist(
        sensorUuid: UUID,
        time: Instant,
        type: SensorDataType,
        value: BigDecimal
    ): Either<SensorHistoryRepositoryError, Unit> = when {
        type in failingTypes -> SensorHistoryRepositoryError.left()
        devices.getDeviceById(sensorUuid).leftOrNull() is DeviceNotFound -> SensorHistoryRepositoryError.left()
        else -> store.getOrPut(sensorUuid) { mutableListOf() }
            .add(SensorHistoryData(time = time, type = type, value = value))
            .let { Unit.right() }
    }
}
