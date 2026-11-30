package org.agrfesta.sh.api.utils

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.domain.failures.NotificationRepositoryError
import org.agrfesta.sh.api.domain.aNotification
import org.junit.jupiter.api.Test

/**
 * The infrastructure failures of [FakeNotificationsRepository], which [NotificationsRepositoryContract]
 * leaves out.
 */
class FakeNotificationsRepositoryTest {
    private val alerts = FakeAlertsRepository()
    private val sut = FakeNotificationsRepository(alerts)

    // givenReadFails()

    @Test
    fun `findAll() returns NotificationRepositoryError when reads fail`() {
        sut.givenNotification(aNotification())
        sut.givenReadFails()

        sut.findAll(offset = 0, limit = 10).shouldBeLeft() shouldBe NotificationRepositoryError
    }

    @Test
    fun `count() returns NotificationRepositoryError when reads fail`() {
        sut.givenNotification(aNotification())
        sut.givenReadFails()

        sut.count().shouldBeLeft() shouldBe NotificationRepositoryError
    }

    // a failed read of the alerts

    @Test
    fun `dispatch() throws IllegalStateException when the alerts read fails`() {
        alerts.givenReadFails()

        shouldThrow<IllegalStateException> { sut.dispatch(aNotification()) }
    }
}
