package org.agrfesta.sh.api.persistence.jdbc.adapters

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingSettingsRepository
import org.agrfesta.sh.api.core.domain.failures.PropertyRepositoryError
import org.agrfesta.sh.api.utils.FakePropertyRepository
import org.agrfesta.sh.api.utils.HeatingSettingsRepositoryContract
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

/**
 * The row [HeatingSettingsPropertyAdapter] reads and writes, checked with the literal key and values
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
}
