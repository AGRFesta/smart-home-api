package org.agrfesta.sh.api.persistence.jdbc.adapters

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.mockk.every
import org.agrfesta.sh.api.core.application.ports.outbounds.alerts.AlertsRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.notifications.NotificationDispatcher
import org.agrfesta.sh.api.core.application.ports.outbounds.notifications.NotificationsRepository
import org.agrfesta.sh.api.core.domain.alerts.AlertLifecycle
import org.agrfesta.sh.api.core.domain.failures.NotificationRepositoryError
import org.agrfesta.sh.api.domain.anAlert
import org.agrfesta.sh.api.utils.NotificationsRepositoryContract
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataAccessResourceFailureException
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

class NotificationsJdbcAdapterTest : AbstractJdbcAdapterTest() {

    @Autowired private lateinit var sut: NotificationsJdbcAdapter
    @Autowired private lateinit var dispatcherAdapter: PersistedNotificationDispatcher
    @Autowired private lateinit var alertsAdapter: AlertsJdbcAdapter
    @Autowired private lateinit var jdbcTemplate: NamedParameterJdbcTemplate

    @Nested
    inner class Contract : NotificationsRepositoryContract() {
        override val sut: NotificationsRepository get() = this@NotificationsJdbcAdapterTest.sut
        override val alerts: AlertsRepository get() = alertsAdapter
        override val dispatcher: NotificationDispatcher get() = dispatcherAdapter
    }

    @Test
    fun `findAll() returns NotificationRepositoryError when a persisted row cannot be mapped to the domain`() {
        // Given a notification row whose event is not a known NotificationEvent
        val alert = anAlert(
            lifecycle = AlertLifecycle.Open,
            openedAt = Instant.now().truncatedTo(ChronoUnit.MICROS)
        )
        alertsAdapter.create(alert).shouldBeRight()
        jdbcTemplate.update(
            """
            INSERT INTO smart_home.notification (uuid, alert_uuid, event, sent_at)
            VALUES (:uuid, :alertUuid, 'FOO', now())
            """,
            mapOf("uuid" to UUID.randomUUID(), "alertUuid" to alert.uuid)
        )

        // When / Then
        withClue("a corrupt row must surface as the typed NotificationRepositoryError, never propagate") {
            sut.findAll(offset = 0, limit = 10)
                .shouldBeLeft()
                .shouldBe(NotificationRepositoryError)
        }
    }

    @Test
    fun `findAll() returns NotificationRepositoryError when fetching fails`() {
        // Given
        every { notificationsRepo.findAll(any(), any()) } throws
            DataAccessResourceFailureException("notifications fetching failure")

        // When / Then
        withClue("a fetching exception must surface as the typed NotificationRepositoryError, never propagate") {
            sut.findAll(offset = 0, limit = 10)
                .shouldBeLeft()
                .shouldBe(NotificationRepositoryError)
        }
    }

    @Test
    fun `count() returns NotificationRepositoryError when counting fails`() {
        // Given
        every { notificationsRepo.count() } throws
            DataAccessResourceFailureException("notifications counting failure")

        // When / Then
        withClue("a counting exception must surface as the typed NotificationRepositoryError, never propagate") {
            sut.count()
                .shouldBeLeft()
                .shouldBe(NotificationRepositoryError)
        }
    }

    @Test
    fun `deleteOlderThan() returns NotificationRepositoryError when pruning fails`() {
        // Given
        every { notificationsRepo.deleteOlderThan(any()) } throws
            DataAccessResourceFailureException("notifications pruning failure")

        // When / Then
        withClue("a pruning exception must surface as the typed NotificationRepositoryError, never propagate") {
            sut.deleteOlderThan(Instant.now())
                .shouldBeLeft()
                .shouldBe(NotificationRepositoryError)
        }
    }
}
