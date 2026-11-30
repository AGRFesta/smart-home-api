package org.agrfesta.sh.api.core.application.usecases.notifications

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.application.readmodels.notifications.NotificationsPageView
import org.agrfesta.sh.api.core.domain.failures.NotificationRepositoryError
import org.agrfesta.sh.api.domain.aNotification
import org.agrfesta.sh.api.utils.FakeAlertsRepository
import org.agrfesta.sh.api.utils.FakeNotificationsRepository
import org.junit.jupiter.api.Test
import java.time.Instant

class GetNotificationsServiceTest {

    private val notificationsRepository = FakeNotificationsRepository(FakeAlertsRepository())

    private val sut = GetNotificationsService(notificationsRepository)

    @Test
    fun `execute() returns the requested page translating page and size into offset and limit`() {
        // Given 42 notifications, most recent first
        val now = Instant.parse("2026-07-09T12:00:00Z")
        val notifications = List(42) { aNotification(sentAt = now.minusSeconds(it.toLong())) }
        notificationsRepository.givenNotification(*notifications.toTypedArray())

        // When
        val result = sut.execute(page = 2, size = 20)

        // Then
        withClue("the page should carry the two oldest notifications and the overall total") {
            result.shouldBeRight() shouldBe NotificationsPageView(
                items = notifications.subList(40, 42),
                page = 2,
                size = 20,
                total = 42L
            )
        }
    }

    /**
     * Regression guard (#194): an infrastructure failure surfaces as the typed use case failure,
     * never as an empty page.
     */
    @Test
    fun `execute() returns the typed failure when the notifications cannot be read`() {
        // Given
        notificationsRepository.givenReadFails()

        // When
        val result = sut.execute(page = 0, size = 20)

        // Then
        result.shouldBeLeft() shouldBe NotificationRepositoryError
    }
}
