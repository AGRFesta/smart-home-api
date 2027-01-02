package org.agrfesta.sh.api.utils

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingSettingsRepository
import org.agrfesta.sh.api.core.domain.failures.PropertyRepositoryError

/**
 * In-memory [HeatingSettingsRepository] for state-based tests: arrange with [givenEnabled], assert on
 * [storedEnabled]. [HeatingSettingsRepositoryContract] holds it to the outcomes of the persistence adapter.
 * [givenReadFails] makes every later [findEnabled] return [PropertyRepositoryError].
 * [givenWriteFails] makes every later [setEnabled] return [PropertyRepositoryError] and store nothing.
 */
class FakeHeatingSettingsRepository : HeatingSettingsRepository {
    private var enabled: Boolean? = null
    private var readFails = false
    private var writeFails = false

    fun givenEnabled(enabled: Boolean) {
        this.enabled = enabled
    }

    fun givenReadFails() {
        readFails = true
    }

    fun givenWriteFails() {
        writeFails = true
    }

    /**
     * The enabled flag last written, or `null` when it was never written.
     */
    fun storedEnabled(): Boolean? = enabled

    override fun findEnabled(): Either<PropertyRepositoryError, Boolean> =
        if (readFails) PropertyRepositoryError.left() else (enabled ?: false).right()

    override fun setEnabled(enabled: Boolean): Either<PropertyRepositoryError, Unit> {
        if (writeFails) return PropertyRepositoryError.left()
        this.enabled = enabled
        return Unit.right()
    }
}
