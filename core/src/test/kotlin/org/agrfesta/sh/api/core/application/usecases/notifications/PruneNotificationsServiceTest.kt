package org.agrfesta.sh.api.core.application.usecases.notifications

import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContainExactly
import io.mockk.every
import io.mockk.mockk
import org.agrfesta.sh.api.core.application.ports.outbounds.TimeProvider
import org.agrfesta.sh.api.core.domain.notifications.RetentionPolicy
import org.agrfesta.sh.api.domain.aNotification
import org.agrfesta.sh.api.utils.FakeAlertsRepository
import org.agrfesta.sh.api.utils.FakeNotificationsRepository
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant

class PruneNotificationsServiceTest {

    private val notificationsRepository = FakeNotificationsRepository(FakeAlertsRepository())
    private val timeProvider: TimeProvider = mockk()
    private val retention = Duration.ofDays(90)

    private val sut = PruneNotificationsService(
        notificationsRepository,
        RetentionPolicy(retention),
        timeProvider
    )

    @Test
    fun `execute() deletes the notifications older than the retention window`() {
        // Given
        val now = Instant.parse("2026-07-09T12:00:00Z")
        every { timeProvider.now() } returns now
        val threshold = now.minus(retention)
        val expired = aNotification(sentAt = threshold.minusSeconds(1))
        val atThreshold = aNotification(sentAt = threshold)
        notificationsRepository.givenNotification(expired, atThreshold)

        // When
        sut.execute()

        // Then
        withClue("the prune threshold should be now minus the retention window") {
            notificationsRepository.storedNotifications().shouldContainExactly(atThreshold)
        }
    }
}
