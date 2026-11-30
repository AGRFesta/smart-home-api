package org.agrfesta.sh.api.utils

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.application.ports.outbounds.alerts.AlertsRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.notifications.NotificationDispatcher
import org.agrfesta.sh.api.core.application.ports.outbounds.notifications.NotificationsRepository
import org.agrfesta.sh.api.core.domain.failures.NotificationRepositoryError
import org.agrfesta.sh.api.domain.aNotification
import org.agrfesta.sh.api.domain.anAlert
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * Domain outcomes of [NotificationsRepository], run on every implementation of the port.
 * Every test starts from empty repositories. The port has no method that writes: the alert that the
 * foreign key requires is created through [alerts], the notifications are written through [dispatcher].
 * `docs/TDD_WORKFLOW.md` § Contract tests of a fake owns the rules of a contract test.
 */
abstract class NotificationsRepositoryContract {

    protected abstract val sut: NotificationsRepository
    protected abstract val alerts: AlertsRepository
    protected abstract val dispatcher: NotificationDispatcher

    // findAll()

    @Test
    fun `findAll() returns the notifications most recent first honouring offset and limit`() {
        // Given
        val alertUuid = storedAlert()
        val base = Instant.now().truncatedTo(ChronoUnit.MICROS)
        val oldest = aNotification(alertUuid = alertUuid, sentAt = base.minusSeconds(120))
        val middle = aNotification(alertUuid = alertUuid, sentAt = base.minusSeconds(60))
        val newest = aNotification(alertUuid = alertUuid, sentAt = base)
        // insertion order deliberately differs from the sent_at order
        dispatcher.dispatch(oldest).shouldBeRight()
        dispatcher.dispatch(newest).shouldBeRight()
        dispatcher.dispatch(middle).shouldBeRight()

        // When / Then
        withClue("the first page must hold the most recent notifications, most recent first") {
            sut.findAll(offset = 0, limit = 2)
                .shouldBeRight()
                .shouldContainExactly(newest, middle)
        }
        withClue("the offset must skip the most recent notifications") {
            sut.findAll(offset = 2, limit = 2)
                .shouldBeRight()
                .shouldContainExactly(oldest)
        }
    }

    @Test
    fun `findAll() breaks sent_at ties by uuid so pagination is stable`() {
        // Given three notifications sharing the exact same sent_at
        val alertUuid = storedAlert()
        val sentAt = Instant.now().truncatedTo(ChronoUnit.MICROS)
        val tied = List(3) { aNotification(alertUuid = alertUuid, sentAt = sentAt) }
            .sortedBy { it.uuid.toString() }
        // insertion order deliberately reversed w.r.t. the expected uuid tiebreaker
        tied.reversed().forEach { dispatcher.dispatch(it).shouldBeRight() }

        // When / Then
        withClue("equal-sent_at rows must come back in a deterministic uuid order, not insertion order") {
            sut.findAll(offset = 0, limit = 10)
                .shouldBeRight()
                .shouldContainExactly(tied)
        }
    }

    // count()

    @Test
    fun `count() returns the overall number of notifications across all pages`() {
        // Given
        val alertUuid = storedAlert()
        repeat(3) {
            dispatcher.dispatch(aNotification(alertUuid = alertUuid)).shouldBeRight()
        }

        // When / Then
        withClue("count() must span all pages, not just the first one") {
            sut.count().shouldBeRight() shouldBe 3L
        }
    }

    // deleteOlderThan()

    @Test
    fun `deleteOlderThan() deletes only the notifications sent before the threshold`() {
        // Given
        val alertUuid = storedAlert()
        val threshold = Instant.now().truncatedTo(ChronoUnit.MICROS)
        val expired = aNotification(alertUuid = alertUuid, sentAt = threshold.minusSeconds(60))
        val retained = aNotification(alertUuid = alertUuid, sentAt = threshold.plusSeconds(60))
        dispatcher.dispatch(expired).shouldBeRight()
        dispatcher.dispatch(retained).shouldBeRight()

        // When
        val deleted = sut.deleteOlderThan(threshold)

        // Then
        withClue("only the notification sent before the threshold should be deleted") {
            deleted.shouldBeRight() shouldBe 1
        }
        withClue("the notification sent after the threshold should survive the prune") {
            sut.findAll(offset = 0, limit = 10)
                .shouldBeRight()
                .shouldContainExactly(retained)
        }
    }

    @Test
    fun `deleteOlderThan() keeps a notification sent exactly at the threshold`() {
        // Given
        val alertUuid = storedAlert()
        val threshold = Instant.now().truncatedTo(ChronoUnit.MICROS)
        val atThreshold = aNotification(alertUuid = alertUuid, sentAt = threshold)
        dispatcher.dispatch(atThreshold).shouldBeRight()

        // When
        val deleted = sut.deleteOlderThan(threshold)

        // Then
        withClue("a notification sent exactly at the threshold should not be deleted") {
            deleted.shouldBeRight() shouldBe 0
        }
        withClue("the notification sent exactly at the threshold should survive the prune") {
            sut.findAll(offset = 0, limit = 10)
                .shouldBeRight()
                .shouldContainExactly(atThreshold)
        }
    }

    // dispatch()

    @Test
    fun `dispatch() returns NotificationRepositoryError when the alert is missing`() {
        // When
        val result = dispatcher.dispatch(aNotification(alertUuid = UUID.randomUUID()))

        // Then
        result.shouldBeLeft() shouldBe NotificationRepositoryError
        withClue("a notification of a missing alert should not be stored") {
            sut.findAll(offset = 0, limit = 10).shouldBeRight().shouldBeEmpty()
        }
    }

    private fun storedAlert(): UUID =
        anAlert(openedAt = Instant.now().truncatedTo(ChronoUnit.MICROS))
            .also { alerts.create(it).shouldBeRight() }
            .uuid
}
