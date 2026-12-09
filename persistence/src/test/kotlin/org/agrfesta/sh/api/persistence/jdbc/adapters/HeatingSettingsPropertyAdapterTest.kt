package org.agrfesta.sh.api.persistence.jdbc.adapters

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingSettingsRepository
import org.agrfesta.sh.api.core.domain.failures.PropertyRepositoryError
import org.agrfesta.sh.api.core.domain.heating.SharedHeatingStrategy.COMFORT
import org.agrfesta.sh.api.core.domain.heating.SharedHeatingStrategy.ECONOMY
import org.agrfesta.sh.api.utils.FakePropertyRepository
import org.agrfesta.sh.api.utils.HeatingSettingsRepositoryContract
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

/**
 * The rows [HeatingSettingsPropertyAdapter] reads and writes, checked with the literal keys and values
 * already stored in the database.
 */
class HeatingSettingsPropertyAdapterTest {
    private val properties = FakePropertyRepository()
    private val sut = HeatingSettingsPropertyAdapter(properties)

    @Nested
    inner class Contract : HeatingSettingsRepositoryContract() {
        override val sut: HeatingSettingsRepository = HeatingSettingsPropertyAdapter(FakePropertyRepository())
    }

    // setEnabled()

    @Test
    fun `setEnabled() Stores true under heating enabled`() {
        sut.setEnabled(true).shouldBeRight()

        properties.storedValue("heating.enabled") shouldBe "true"
    }

    @Test
    fun `setEnabled() Stores false under heating enabled`() {
        sut.setEnabled(false).shouldBeRight()

        properties.storedValue("heating.enabled") shouldBe "false"
    }

    @Test
    fun `setEnabled() Returns PropertyRepositoryError when the upsert fails`() {
        properties.givenUpsertFails()

        sut.setEnabled(true).shouldBeLeft() shouldBe PropertyRepositoryError
    }

    // findEnabled()

    @Test
    fun `findEnabled() Returns true when heating enabled holds true in any case`() {
        properties.givenProperty("heating.enabled", "TRUE")

        sut.findEnabled().shouldBeRight() shouldBe true
    }

    @Test
    fun `findEnabled() Returns false when heating enabled holds a value other than true`() {
        properties.givenProperty("heating.enabled", "yes")

        sut.findEnabled().shouldBeRight() shouldBe false
    }

    @Test
    fun `findEnabled() Returns PropertyRepositoryError when the read fails`() {
        properties.givenProperty("heating.enabled", "true")
        properties.givenReadFails()

        sut.findEnabled().shouldBeLeft() shouldBe PropertyRepositoryError
    }

    // setStrategy()

    @Test
    fun `setStrategy() Stores the strategy name under heating strategy`() {
        sut.setStrategy(COMFORT).shouldBeRight()

        properties.storedValue("heating.strategy") shouldBe "COMFORT"
    }

    @Test
    fun `setStrategy() Returns PropertyRepositoryError when the upsert fails`() {
        properties.givenUpsertFails()

        sut.setStrategy(ECONOMY).shouldBeLeft() shouldBe PropertyRepositoryError
    }

    // findStrategy()

    @Test
    fun `findStrategy() Returns the strategy named by heating strategy`() {
        properties.givenProperty("heating.strategy", "ECONOMY")

        sut.findStrategy().shouldBeRight() shouldBe ECONOMY
    }

    @Test
    fun `findStrategy() Returns the strategy named by heating strategy ignoring case and surrounding spaces`() {
        properties.givenProperty("heating.strategy", "  comfort  ")

        sut.findStrategy().shouldBeRight() shouldBe COMFORT
    }

    @Test
    fun `findStrategy() Returns null when heating strategy names no strategy`() {
        properties.givenProperty("heating.strategy", "TURBO")

        withClue("an invalid stored strategy should read as no strategy") {
            sut.findStrategy().shouldBeRight().shouldBeNull()
        }
    }

    @Test
    fun `findStrategy() Returns PropertyRepositoryError when the read fails`() {
        properties.givenProperty("heating.strategy", "ECONOMY")
        properties.givenReadFails()

        sut.findStrategy().shouldBeLeft() shouldBe PropertyRepositoryError
    }
}
