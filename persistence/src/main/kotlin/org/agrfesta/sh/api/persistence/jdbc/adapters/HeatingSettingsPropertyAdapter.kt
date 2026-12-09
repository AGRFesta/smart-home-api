package org.agrfesta.sh.api.persistence.jdbc.adapters

import arrow.core.Either
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingSettingsRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.settings.PropertyRepository
import org.agrfesta.sh.api.core.domain.failures.PropertyRepositoryError
import org.agrfesta.sh.api.core.domain.heating.SharedHeatingStrategy
import org.agrfesta.sh.api.utils.LoggerDelegate
import org.springframework.stereotype.Service

/**
 * Stores the heating settings as two entries of [PropertyRepository]: the flag as `"true"` or `"false"`,
 * the strategy as its [SharedHeatingStrategy.name].
 */
@Service
class HeatingSettingsPropertyAdapter(
    private val propertyRepository: PropertyRepository
) : HeatingSettingsRepository {
    private val logger by LoggerDelegate()

    private companion object {
        // ❗️ The keys and the value formats name the rows already in the database: changing one loses the setting.
        const val HEATING_ENABLED_KEY = "heating.enabled"
        const val HEATING_STRATEGY_KEY = "heating.strategy"
    }

    override fun findEnabled(): Either<PropertyRepositoryError, Boolean> =
        propertyRepository.findEntry(HEATING_ENABLED_KEY)
            .mapLeft { PropertyRepositoryError }
            .map { it?.value?.equals("true", ignoreCase = true) ?: false }

    override fun setEnabled(enabled: Boolean): Either<PropertyRepositoryError, Unit> =
        propertyRepository.upsert(HEATING_ENABLED_KEY, enabled.toString())

    override fun findStrategy(): Either<PropertyRepositoryError, SharedHeatingStrategy?> =
        propertyRepository.findEntry(HEATING_STRATEGY_KEY)
            .mapLeft { PropertyRepositoryError }
            .map { entry -> entry?.value?.toSharedHeatingStrategy() }

    override fun setStrategy(strategy: SharedHeatingStrategy): Either<PropertyRepositoryError, Unit> =
        propertyRepository.upsert(HEATING_STRATEGY_KEY, strategy.name)

    private fun String.toSharedHeatingStrategy(): SharedHeatingStrategy? {
        val strategy = SharedHeatingStrategy.fromName(this)
        if (strategy == null) logger.error("'$this' stored in $HEATING_STRATEGY_KEY is not a valid heating strategy")
        return strategy
    }
}
