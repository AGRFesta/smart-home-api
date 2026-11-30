package org.agrfesta.sh.api.utils

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.right
import org.agrfesta.sh.api.core.application.ports.outbounds.alerts.AlertsRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.notifications.NotificationDispatcher
import org.agrfesta.sh.api.core.application.ports.outbounds.notifications.NotificationsRepository
import org.agrfesta.sh.api.core.domain.failures.GetNotificationsFailure
import org.agrfesta.sh.api.core.domain.failures.NotificationDispatchFailure
import org.agrfesta.sh.api.core.domain.failures.NotificationRepositoryError
import org.agrfesta.sh.api.core.domain.failures.PruneNotificationsFailure
import org.agrfesta.sh.api.core.domain.notifications.Notification
import java.time.Instant
import java.util.UUID

/**
 * In-memory [NotificationsRepository] for state-based tests: arrange with [givenNotification], assert on
 * [storedNotifications]. [NotificationsRepositoryContract] keeps its outcomes aligned with the JDBC
 * adapter. [givenReadFails] makes every later read return [NotificationRepositoryError].
 *
 * The fake implements [NotificationDispatcher] too, because in production both ports write and read the
 * same table, and the contract writes the notifications through it. [dispatch] returns
 * [NotificationRepositoryError] when [alerts] does not hold the alert, as the adapter does on a foreign
 * key violation. A failed read of [alerts] throws [IllegalStateException]: the adapter does not read the
 * alerts, so the failure has no outcome to mirror and is an error of the test set-up. A [dispatch] with a uuid already
 * stored replaces the notification, where the adapter rejects it on the primary key. The fake does not
 * replace the [NotificationDispatcher] mocks of the core tests: there the dispatch is the contract under
 * test.
 */
class FakeNotificationsRepository(
    private val alerts: AlertsRepository
) : NotificationsRepository, NotificationDispatcher {
    private val store = linkedMapOf<UUID, Notification>()
    private var readFails = false

    /** Stores [notifications] as they are, with no check of the alert. */
    fun givenNotification(vararg notifications: Notification) {
        notifications.forEach { store[it.uuid] = it }
    }

    fun givenReadFails() {
        readFails = true
    }

    /** Every stored notification in insertion order. */
    fun storedNotifications(): Collection<Notification> = store.values.toList()

    /**
     * Mirrors `ORDER BY sent_at DESC, uuid` of the adapter. PostgreSQL compares uuids byte by byte, which
     * is the order of their strings, not the signed order of [UUID.compareTo].
     */
    override fun findAll(offset: Int, limit: Int): Either<GetNotificationsFailure, Collection<Notification>> =
        if (readFails) {
            NotificationRepositoryError.left()
        } else {
            store.values
                .sortedWith(compareByDescending<Notification> { it.sentAt }.thenBy { it.uuid.toString() })
                .drop(offset)
                .take(limit)
                .right()
        }

    override fun count(): Either<GetNotificationsFailure, Long> =
        if (readFails) NotificationRepositoryError.left() else store.size.toLong().right()

    override fun deleteOlderThan(threshold: Instant): Either<PruneNotificationsFailure, Int> {
        val expired = store.values.filter { it.sentAt.isBefore(threshold) }
        expired.forEach { store.remove(it.uuid) }
        return expired.size.right()
    }

    override fun dispatch(notification: Notification): Either<NotificationDispatchFailure, Unit> =
        if (alertExists(notification.alertUuid)) {
            store.set(notification.uuid, notification).right()
        } else {
            NotificationRepositoryError.left()
        }

    private fun alertExists(alertUuid: UUID) =
        alerts.getAlerts()
            .getOrElse { error("The alerts read failed, so dispatch cannot check the foreign key: $it") }
            .any { it.uuid == alertUuid }
}
