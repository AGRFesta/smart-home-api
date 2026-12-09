package org.agrfesta.sh.api.core.application.usecases.heating

import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingSettingsRepository
import org.agrfesta.sh.api.core.domain.commons.Percentage
import org.agrfesta.sh.api.core.domain.heating.HeatingDecider
import org.agrfesta.sh.api.core.domain.heating.SharedHeatingStrategy
import org.agrfesta.sh.api.core.domain.heating.SharedHeatingStrategy.COMFORT
import org.agrfesta.sh.api.core.domain.heating.SharedHeatingStrategy.ECONOMY
import org.agrfesta.sh.api.core.domain.heating.decideComfort
import org.agrfesta.sh.api.core.domain.heating.decideEconomy
import org.agrfesta.sh.api.utils.LoggerDelegate

/**
 * Thin selector that resolves the active [SharedHeatingStrategy] from [HeatingSettingsRepository] and exposes
 * it as a pure [HeatingDecider].
 *
 * When no valid strategy is stored, or the read fails, it falls back to [defaultStrategy] so the system
 * remains operational. The selector performs no heating I/O: it only chooses which pure decision to apply.
 */
class HeatingStrategySelector(
    private val defaultStrategy: SharedHeatingStrategy,
    private val economyThreshold: Percentage,
    private val heatingSettingsRepository: HeatingSettingsRepository
) {
    private val logger by LoggerDelegate()

    fun select(): HeatingDecider = when (resolveStrategy()) {
        COMFORT -> ::decideComfort
        ECONOMY -> { areas -> decideEconomy(areas, economyThreshold) }
    }

    private fun resolveStrategy(): SharedHeatingStrategy =
        heatingSettingsRepository.findStrategy().fold(
            ifLeft = {
                logger.error("Unable to read the heating strategy. Falling back to ${defaultStrategy.name}.")
                defaultStrategy
            },
            ifRight = { strategy ->
                strategy ?: defaultStrategy.also {
                    logger.error("No valid heating strategy is stored. Falling back to ${it.name}.")
                }
            }
        )
}
