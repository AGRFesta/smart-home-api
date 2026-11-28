package org.agrfesta.sh.api.persistence.jdbc.adapters

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.mockk.every
import org.agrfesta.sh.api.core.application.ports.outbounds.alerts.AlertsRepository
import org.agrfesta.sh.api.core.domain.alerts.AlertLifecycle
import org.agrfesta.sh.api.core.domain.failures.AlertRepositoryError
import org.agrfesta.sh.api.domain.anAlert
import org.agrfesta.sh.api.utils.AlertsRepositoryContract
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataAccessResourceFailureException
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import java.time.Instant
import java.util.UUID

class AlertsJdbcAdapterTest : AbstractJdbcAdapterTest() {

    @Autowired private lateinit var adapter: AlertsJdbcAdapter
    @Autowired private lateinit var jdbcTemplate: NamedParameterJdbcTemplate

    @Nested
    inner class Contract : AlertsRepositoryContract() {
        override val sut: AlertsRepository get() = adapter
    }

    @Test
    fun `create() returns AlertRepositoryError when persistence fails`() {
        // Given
        every { alertsRepo.persist(any()) } throws DataAccessResourceFailureException("alert creation failure")

        // When / Then
        adapter.create(anAlert())
            .shouldBeLeft()
            .shouldBe(AlertRepositoryError)
    }

    @Test
    fun `getAlerts() returns AlertRepositoryError when fetching fails`() {
        // Given
        every { alertsRepo.findAlerts(any()) } throws DataAccessResourceFailureException("alerts fetching failure")

        // When / Then
        adapter.getAlerts()
            .shouldBeLeft()
            .shouldBe(AlertRepositoryError)
    }

    @Test
    fun `updateLastNotifiedAt() returns AlertRepositoryError when persistence fails`() {
        // Given
        every { alertsRepo.updateLastNotifiedAt(any(), any()) } throws
            DataAccessResourceFailureException("last_notified_at tracking failure")

        // When / Then
        withClue("a tracking exception must surface as the typed AlertRepositoryError, never propagate") {
            adapter.updateLastNotifiedAt(UUID.randomUUID(), Instant.now())
                .shouldBeLeft()
                .shouldBe(AlertRepositoryError)
        }
    }

    @Test
    fun `resolve() returns AlertRepositoryError when persistence fails`() {
        // Given
        every { alertsRepo.updateResolution(any()) } throws
            DataAccessResourceFailureException("alert resolution failure")

        // When / Then
        adapter.resolve(anAlert(lifecycle = AlertLifecycle.Resolved(Instant.now())))
            .shouldBeLeft()
            .shouldBe(AlertRepositoryError)
    }

    @Test
    fun `getAlerts() returns AlertRepositoryError when a persisted row cannot be mapped to the domain`() {
        // Given a DEVICE-scoped row whose target is not a valid UUID
        jdbcTemplate.update(
            """
            INSERT INTO smart_home.alert (uuid, type, scope, target, status, opened_at)
            VALUES (:uuid, 'BATTERY_LOW', 'DEVICE', 'not-a-uuid', 'OPEN', now())
            """,
            mapOf("uuid" to UUID.randomUUID())
        )

        // When / Then
        adapter.getAlerts()
            .shouldBeLeft()
            .shouldBe(AlertRepositoryError)
    }
}
