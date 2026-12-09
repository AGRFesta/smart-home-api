package org.agrfesta.sh.api.utils

import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingSettingsRepository
import org.agrfesta.sh.api.core.domain.heating.SharedHeatingStrategy.COMFORT
import org.agrfesta.sh.api.core.domain.heating.SharedHeatingStrategy.ECONOMY
import org.junit.jupiter.api.Test

/**
 * Domain outcomes of [HeatingSettingsRepository], run on every implementation of the port.
 * Every test expects a repository where no setting was written, and the contract does not clear it:
 * each implementing test class must return a new [sut] for each test.
 * `docs/TDD_WORKFLOW.md` § Contract tests of a fake owns the rules of a contract test.
 */
abstract class HeatingSettingsRepositoryContract {

    protected abstract val sut: HeatingSettingsRepository

    // findEnabled()

    @Test
    fun `findEnabled() Returns false when the flag was never written`() {
        sut.findEnabled().shouldBeRight() shouldBe false
    }

    @Test
    fun `findEnabled() Returns true after setEnabled(true)`() {
        sut.setEnabled(true).shouldBeRight()

        sut.findEnabled().shouldBeRight() shouldBe true
    }

    @Test
    fun `findEnabled() Returns false after setEnabled(false) overwrites an enabled flag`() {
        sut.setEnabled(true).shouldBeRight()

        sut.setEnabled(false).shouldBeRight()

        sut.findEnabled().shouldBeRight() shouldBe false
    }

    // findStrategy()

    @Test
    fun `findStrategy() Returns null when the strategy was never written`() {
        sut.findStrategy().shouldBeRight().shouldBeNull()
    }

    @Test
    fun `findStrategy() Returns the strategy written by setStrategy()`() {
        sut.setStrategy(COMFORT).shouldBeRight()

        sut.findStrategy().shouldBeRight() shouldBe COMFORT
    }

    @Test
    fun `findStrategy() Returns the last strategy written when setStrategy() overwrites it`() {
        sut.setStrategy(COMFORT).shouldBeRight()

        sut.setStrategy(ECONOMY).shouldBeRight()

        sut.findStrategy().shouldBeRight() shouldBe ECONOMY
    }

    // independence of the two settings

    @Test
    fun `setStrategy() Leaves the enabled flag unchanged`() {
        sut.setEnabled(true).shouldBeRight()

        sut.setStrategy(ECONOMY).shouldBeRight()

        sut.findEnabled().shouldBeRight() shouldBe true
    }
}
