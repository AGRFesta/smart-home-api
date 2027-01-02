package org.agrfesta.sh.api.persistence.jdbc.adapters

import arrow.core.Either
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingSettingsRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.settings.PropertyRepository
import org.agrfesta.sh.api.core.domain.failures.PropertyRepositoryError
import org.springframework.stereotype.Service

/**
 * Stores the heating settings as an entry of [PropertyRepository]: the flag as `"true"` or `"false"`.
 */
@Service
class HeatingSettingsPropertyAdapter(
    private val propertyRepository: PropertyRepository
) : HeatingSettingsRepository {

    private companion object {
        // ❗️ The key and the value format name the row already in the database: changing one loses the setting.
        const val HEATING_ENABLED_KEY = "heating.enabled"
    }

    override fun findEnabled(): Either<PropertyRepositoryError, Boolean> =
        propertyRepository.findEntry(HEATING_ENABLED_KEY)
            .mapLeft { PropertyRepositoryError }
            .map { it?.value?.equals("true", ignoreCase = true) ?: false }

    override fun setEnabled(enabled: Boolean): Either<PropertyRepositoryError, Unit> =
        propertyRepository.upsert(HEATING_ENABLED_KEY, enabled.toString())
}
