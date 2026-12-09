package org.agrfesta.sh.api.utils

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.withClue
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.domain.failures.PropertyRepositoryError
import org.agrfesta.sh.api.core.domain.heating.SharedHeatingStrategy.COMFORT
import org.junit.jupiter.api.Test

/**
 * The infrastructure failures of [FakeHeatingSettingsRepository].
 */
class FakeHeatingSettingsRepositoryTest {
    private val sut = FakeHeatingSettingsRepository()

    // givenReadFails()

    @Test
    fun `findEnabled() Returns PropertyRepositoryError when reads fail`() {
        sut.givenEnabled(true)
        sut.givenReadFails()

        sut.findEnabled().shouldBeLeft() shouldBe PropertyRepositoryError
    }

    @Test
    fun `findStrategy() Returns PropertyRepositoryError when reads fail`() {
        sut.givenStrategy(COMFORT)
        sut.givenReadFails()

        sut.findStrategy().shouldBeLeft() shouldBe PropertyRepositoryError
    }

    // givenWriteFails()

    @Test
    fun `setEnabled() Returns PropertyRepositoryError and stores nothing when writes fail`() {
        sut.givenWriteFails()

        sut.setEnabled(true).shouldBeLeft() shouldBe PropertyRepositoryError

        withClue("a failed write should store no flag") {
            sut.storedEnabled().shouldBeNull()
        }
    }

    @Test
    fun `setStrategy() Returns PropertyRepositoryError and stores nothing when writes fail`() {
        sut.givenWriteFails()

        sut.setStrategy(COMFORT).shouldBeLeft() shouldBe PropertyRepositoryError

        withClue("a failed write should store no strategy") {
            sut.storedStrategy().shouldBeNull()
        }
    }
}
