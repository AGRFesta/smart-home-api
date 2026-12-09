package org.agrfesta.sh.api.utils

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingSettingsRepository
import org.agrfesta.sh.api.core.domain.failures.PropertyRepositoryError
import org.agrfesta.sh.api.core.domain.heating.SharedHeatingStrategy

/**
 * In-memory [HeatingSettingsRepository] for state-based tests: arrange with [givenEnabled] and
 * [givenStrategy], assert on [storedEnabled] and [storedStrategy]. [HeatingSettingsRepositoryContract]
 * holds it to the outcomes of the persistence adapter.
 * [givenReadFails] makes every later [findEnabled] and [findStrategy] return [PropertyRepositoryError].
 * [givenWriteFails] makes every later [setEnabled] and [setStrategy] return [PropertyRepositoryError] and
 * store nothing.
 */
class FakeHeatingSettingsRepository : HeatingSettingsRepository {
    private var enabled: Boolean? = null
    private var strategy: SharedHeatingStrategy? = null
    private var readFails = false
    private var writeFails = false

    fun givenEnabled(enabled: Boolean) {
        this.enabled = enabled
    }

    fun givenStrategy(strategy: SharedHeatingStrategy) {
        this.strategy = strategy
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

    /**
     * The strategy last written, or `null` when it was never written.
     */
    fun storedStrategy(): SharedHeatingStrategy? = strategy

    override fun findEnabled(): Either<PropertyRepositoryError, Boolean> =
        if (readFails) PropertyRepositoryError.left() else (enabled ?: false).right()

    override fun setEnabled(enabled: Boolean): Either<PropertyRepositoryError, Unit> {
        if (writeFails) return PropertyRepositoryError.left()
        this.enabled = enabled
        return Unit.right()
    }

    override fun findStrategy(): Either<PropertyRepositoryError, SharedHeatingStrategy?> =
        if (readFails) PropertyRepositoryError.left() else strategy.right()

    override fun setStrategy(strategy: SharedHeatingStrategy): Either<PropertyRepositoryError, Unit> {
        if (writeFails) return PropertyRepositoryError.left()
        this.strategy = strategy
        return Unit.right()
    }
}
