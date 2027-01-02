package org.agrfesta.sh.api.core.domain.heating

import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.devices.ActuatorStatus
import java.math.BigDecimal

private val HYSTERESIS: Temperature = Temperature.of(BigDecimal.ONE)

/**
 * Pure heating decision: returns the desired [HeaterCommand] for a shared heater given the snapshots of the
 * areas it serves. The heater is ON when at least one area requires heating, otherwise OFF. Without areas
 * the command is [HeaterCommand.NONE]. No I/O, no logging.
 */
fun decideHeaterCommand(areas: Collection<HeatableAreaSnapshot>): HeaterCommand = when {
    areas.isEmpty() -> HeaterCommand.NONE
    areas.any { it.requiresHeating() } -> HeaterCommand.ON
    else -> HeaterCommand.OFF
}

private fun HeatableAreaSnapshot.requiresHeating(): Boolean {
    val current = currentTemperature ?: return false
    val target = targetTemperature ?: return false
    return when {
        current > target + HYSTERESIS -> false
        current < target - HYSTERESIS -> true
        else -> when (heaterStatus) { // in-band
            ActuatorStatus.ON -> true
            ActuatorStatus.OFF -> false
            ActuatorStatus.UNDEFINED -> current <= target
        }
    }
}
