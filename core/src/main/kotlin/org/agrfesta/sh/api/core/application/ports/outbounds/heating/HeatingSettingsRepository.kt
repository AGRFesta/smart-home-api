package org.agrfesta.sh.api.core.application.ports.outbounds.heating

import arrow.core.Either
import org.agrfesta.sh.api.core.domain.failures.PropertyRepositoryError

/**
 * Outbound port reading and writing the heating settings: whether heating is enabled. Every method returns
 * [PropertyRepositoryError] when the storage fails.
 */
interface HeatingSettingsRepository {

    /**
     * Returns whether heating is enabled; `false` when the setting was never written.
     */
    fun findEnabled(): Either<PropertyRepositoryError, Boolean>

    fun setEnabled(enabled: Boolean): Either<PropertyRepositoryError, Unit>
}
