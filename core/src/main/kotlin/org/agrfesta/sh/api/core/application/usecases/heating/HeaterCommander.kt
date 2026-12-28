package org.agrfesta.sh.api.core.application.usecases.heating

import arrow.core.Either
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.Heater
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeaterStatesRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.home.HomeStateRefreshPublisher
import org.agrfesta.sh.api.core.domain.failures.ActuatorOperationFailure
import org.agrfesta.sh.api.utils.LoggerDelegate
import org.springframework.stereotype.Service

/**
 * Sends ON and OFF to the heaters. After each successful command it stores the state of the heater and refreshes
 * the dashboard clients. A state that cannot be stored does not change the outcome of the command.
 *
 * ❗️ Every command to a heater must pass through this class: one sent directly to the driver leaves the stored state,
 * and so the dashboard, wrong.
 */
@Service
class HeaterCommander(
    private val heaterStatesRepository: HeaterStatesRepository,
    private val homeStateRefreshPublisher: HomeStateRefreshPublisher
) {
    private val logger by LoggerDelegate()

    fun turnOn(heater: Heater): Either<ActuatorOperationFailure, Unit> =
        callHeater(logger) { heater.on() }.onRight { recordState(heater, isOn = true) }

    fun turnOff(heater: Heater): Either<ActuatorOperationFailure, Unit> =
        callHeater(logger) { heater.off() }.onRight { recordState(heater, isOn = false) }

    private fun recordState(heater: Heater, isOn: Boolean) {
        heaterStatesRepository.save(heater.uuid, isOn).onRight { homeStateRefreshPublisher.publish() }
    }
}
