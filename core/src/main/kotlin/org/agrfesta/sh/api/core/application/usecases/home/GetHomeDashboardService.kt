package org.agrfesta.sh.api.core.application.usecases.home

import arrow.core.Either
import arrow.core.getOrElse
import org.agrfesta.sh.api.core.application.devices.DeviceModelCatalog
import org.agrfesta.sh.api.core.application.ports.inbounds.home.GetHomeDashboardUseCase
import org.agrfesta.sh.api.core.application.ports.outbounds.TimeProvider
import org.agrfesta.sh.api.core.application.ports.outbounds.alerts.AlertsRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasWithDevicesRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeaterStatesRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingSettingsRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.sensors.SensorsCurrentReadingsRepository
import org.agrfesta.sh.api.core.application.readmodels.areas.AreaWithDevicesView
import org.agrfesta.sh.api.core.application.readmodels.commons.FieldFailure
import org.agrfesta.sh.api.core.application.readmodels.commons.FieldResult
import org.agrfesta.sh.api.core.application.readmodels.commons.FieldSuccess
import org.agrfesta.sh.api.core.application.readmodels.home.AreaDashboardView
import org.agrfesta.sh.api.core.application.readmodels.home.GlobalStateView
import org.agrfesta.sh.api.core.application.readmodels.home.HeatingView
import org.agrfesta.sh.api.core.application.readmodels.home.HomeDashboardView
import org.agrfesta.sh.api.core.application.readmodels.home.HumidityView
import org.agrfesta.sh.api.core.application.readmodels.home.MeasurementsView
import org.agrfesta.sh.api.core.application.usecases.heating.AreaHeatingScheduleFinder
import org.agrfesta.sh.api.core.domain.alerts.Alert
import org.agrfesta.sh.api.core.domain.alerts.AlertStatus
import org.agrfesta.sh.api.core.domain.alerts.AlertTarget
import org.agrfesta.sh.api.core.domain.alerts.AlertType
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.commons.ThermoHygroData
import org.agrfesta.sh.api.core.domain.commons.average
import org.agrfesta.sh.api.core.domain.failures.GetAlertsFailure
import org.agrfesta.sh.api.core.domain.failures.GetHomeDashboardFailure
import org.agrfesta.sh.api.core.domain.failures.HomeDashboardStorageFailure
import org.agrfesta.sh.api.core.domain.failures.ReadingsLookupFailure
import org.agrfesta.sh.api.core.domain.heating.SharedHeatingStrategy
import org.springframework.stereotype.Service
import java.math.BigDecimal
import java.time.LocalDateTime
import java.util.UUID

@Service
@Suppress("LongParameterList")
class GetHomeDashboardService(
    private val heatingSettingsRepository: HeatingSettingsRepository,
    private val areasWithDevicesRepository: AreasWithDevicesRepository,
    private val sensorsCurrentReadingsRepository: SensorsCurrentReadingsRepository,
    private val scheduleFinder: AreaHeatingScheduleFinder,
    private val timeProvider: TimeProvider,
    private val alertsRepository: AlertsRepository,
    private val catalog: DeviceModelCatalog,
    private val heaterStatesRepository: HeaterStatesRepository
) : GetHomeDashboardUseCase {

    override fun execute(): Either<GetHomeDashboardFailure, HomeDashboardView> {
        val currentTime = timeProvider.currentLocalDateTime()
        val heatingActive = resolveHeatingActive()
        return areasWithDevicesRepository.getAllAreasWithDevices()
            .mapLeft { HomeDashboardStorageFailure }
            .map { areas ->
                val openAlerts = alertsRepository.getAlerts(AlertStatus.OPEN)
                // Without the stored states, the state of every heater is unknown.
                val heaterStates = heaterStatesRepository.findAll().getOrElse { emptyMap() }
                HomeDashboardView(
                    globalState = GlobalStateView(
                        heatingActive = heatingActive,
                        strategy = resolveStrategy()
                    ),
                    areas = areas.map { area ->
                        val readings = area.sensors.map { sensorsCurrentReadingsRepository.findBy(it) }
                        AreaDashboardView(
                            id = area.uuid,
                            name = area.name,
                            measurements = MeasurementsView(
                                heating = HeatingView(
                                    currentTemperature = resolveCurrentTemperature(readings),
                                    targetTemperature = resolveTargetTemperature(area, currentTime),
                                    heaterOn = resolveHeaterOn(area, heaterStates)
                                ),
                                humidity = HumidityView(
                                    relative = resolveRelativeHumidity(readings)
                                )
                            ),
                            activeAlerts = resolveActiveAlerts(area, openAlerts)
                        )
                    }
                )
            }
    }

    private fun resolveActiveAlerts(
        area: AreaWithDevicesView,
        openAlerts: Either<GetAlertsFailure, Collection<Alert>>
    ): FieldResult<Set<AlertType>> =
        openAlerts.fold(
            { FieldFailure("Unable to retrieve active alerts") },
            { alerts ->
                val areaDeviceIds = (area.sensors + area.actuators).map { it.uuid }.toSet()
                FieldSuccess(
                    alerts
                        .filter { (it.target as? AlertTarget.Device)?.deviceId in areaDeviceIds }
                        .map { it.type }
                        .toSet()
                )
            }
        )

    private fun resolveHeatingActive(): FieldResult<Boolean> =
        heatingSettingsRepository.findEnabled()
            .fold(
                { FieldFailure("Unable to retrieve heating status") },
                { FieldSuccess(it) }
            )

    private fun resolveStrategy(): FieldResult<SharedHeatingStrategy?> =
        heatingSettingsRepository.findStrategy()
            .fold(
                { FieldFailure("Unable to retrieve heating strategy") },
                { FieldSuccess(it) }
            )

    private fun resolveCurrentTemperature(
        readings: List<Either<ReadingsLookupFailure, ThermoHygroData?>>
    ): FieldResult<Temperature?> {
        if (readings.isEmpty()) return FieldSuccess(null)
        val successful = readings.filter { it.isRight() }
        if (successful.isEmpty()) return FieldFailure("Unable to retrieve area temperature readings")
        val temperatures = successful.mapNotNull { it.getOrNull()?.temperature }
        return FieldSuccess(temperatures.average())
    }

    private fun resolveRelativeHumidity(
        readings: List<Either<ReadingsLookupFailure, ThermoHygroData?>>
    ): FieldResult<BigDecimal?> {
        if (readings.isEmpty()) return FieldSuccess(null)
        val successful = readings.filter { it.isRight() }
        if (successful.isEmpty()) return FieldFailure("Unable to retrieve area humidity readings")
        val humidities = successful.mapNotNull { it.getOrNull()?.relativeHumidity }
        return FieldSuccess(humidities.average())
    }

    /**
     * Whether at least one heater of the area is on; null for an area without a heater. A heater absent from
     * [heaterStates] has an unknown state: the result is then a failure, unless another heater is on.
     */
    private fun resolveHeaterOn(area: AreaWithDevicesView, heaterStates: Map<UUID, Boolean>): FieldResult<Boolean?> {
        val states = area.actuators.filter { catalog.isHeater(it.model) }.map { heaterStates[it.uuid] }
        return when {
            states.isEmpty() -> FieldSuccess(null)
            true in states -> FieldSuccess(true)
            null in states -> FieldFailure("Unable to determine whether the heating is on")
            else -> FieldSuccess(false)
        }
    }

    /** Null for an area without a heater: no device would reach the target of its setting. */
    private fun resolveTargetTemperature(
        area: AreaWithDevicesView,
        currentTime: LocalDateTime
    ): FieldResult<Temperature?> =
        if (area.actuators.any { catalog.isHeater(it.model) }) {
            resolveScheduledTarget(area.uuid, currentTime)
        } else {
            FieldSuccess(null)
        }

    private fun resolveScheduledTarget(areaId: UUID, currentTime: LocalDateTime): FieldResult<Temperature?> =
        scheduleFinder.findScheduleOf(areaId)
            .fold(
                { FieldFailure("Unable to retrieve area target temperature") },
                { setting ->
                    FieldSuccess(setting?.targetTemperatureAt(currentTime.dayOfWeek, currentTime.toLocalTime()))
                }
            )
}
