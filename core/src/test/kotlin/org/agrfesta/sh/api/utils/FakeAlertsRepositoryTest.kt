package org.agrfesta.sh.api.utils

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.domain.alerts.AlertLifecycle
import org.agrfesta.sh.api.core.domain.failures.AlertRepositoryError
import org.agrfesta.sh.api.domain.anAlert
import org.junit.jupiter.api.Test
import java.time.Instant

/**
 * The infrastructure failures of [FakeAlertsRepository], which [AlertsRepositoryContract] leaves out.
 */
class FakeAlertsRepositoryTest {
    private val sut = FakeAlertsRepository()

    // givenReadFails()

    @Test
    fun `getAlerts() returns AlertRepositoryError when reads fail`() {
        sut.givenAlert(anAlert())
        sut.givenReadFails()

        sut.getAlerts().shouldBeLeft() shouldBe AlertRepositoryError
    }

    // givenWriteFails()

    @Test
    fun `create() returns AlertRepositoryError and stores nothing when writes fail`() {
        sut.givenWriteFails()

        sut.create(anAlert()).shouldBeLeft() shouldBe AlertRepositoryError

        withClue("a failed create should store no alert") {
            sut.storedAlerts().shouldBeEmpty()
        }
    }

    @Test
    fun `resolve() returns AlertRepositoryError and keeps the stored alert when writes fail`() {
        val alert = anAlert(lifecycle = AlertLifecycle.Open).also { sut.givenAlert(it) }
        sut.givenWriteFails()

        sut.resolve(alert.copy(lifecycle = AlertLifecycle.Resolved(Instant.now())))
            .shouldBeLeft() shouldBe AlertRepositoryError

        withClue("a failed resolve should leave the stored alert unchanged") {
            sut.storedAlerts().shouldContainExactly(alert)
        }
    }

    @Test
    fun `updateLastNotifiedAt() returns AlertRepositoryError and keeps the stored alert when writes fail`() {
        val alert = anAlert(lastNotifiedAt = null).also { sut.givenAlert(it) }
        sut.givenWriteFails()

        sut.updateLastNotifiedAt(alert.uuid, Instant.now()).shouldBeLeft() shouldBe AlertRepositoryError

        withClue("a failed tracking should leave the stored alert unchanged") {
            sut.storedAlerts().shouldContainExactly(alert)
        }
    }
}
