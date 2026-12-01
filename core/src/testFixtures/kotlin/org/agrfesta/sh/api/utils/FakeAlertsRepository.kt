package org.agrfesta.sh.api.utils

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import org.agrfesta.sh.api.core.application.ports.outbounds.alerts.AlertsRepository
import org.agrfesta.sh.api.core.domain.alerts.Alert
import org.agrfesta.sh.api.core.domain.alerts.AlertStatus
import org.agrfesta.sh.api.core.domain.failures.AlertAlreadyOpen
import org.agrfesta.sh.api.core.domain.failures.AlertCreationFailure
import org.agrfesta.sh.api.core.domain.failures.AlertNotificationTrackingFailure
import org.agrfesta.sh.api.core.domain.failures.AlertRepositoryError
import org.agrfesta.sh.api.core.domain.failures.AlertResolutionFailure
import org.agrfesta.sh.api.core.domain.failures.GetAlertsFailure
import java.time.Instant
import java.util.UUID

/**
 * In-memory [AlertsRepository] for state-based tests: arrange with [givenAlert], assert on [storedAlert]
 * and [storedAlerts]. [AlertsRepositoryContract] keeps its outcomes aligned with the JDBC adapter.
 * [givenReadFails] makes every later [getAlerts] return [AlertRepositoryError]; [givenWriteFails] makes
 * every later write return [AlertRepositoryError] and change nothing. [readsOf] counts the [getAlerts]
 * calls for a status, failed ones included.
 */
class FakeAlertsRepository : AlertsRepository {
    private val store = linkedMapOf<UUID, Alert>()
    private val reads = mutableListOf<AlertStatus?>()
    private var readFails = false
    private var writeFails = false

    /** Stores [alerts] as they are, with no check of the one-OPEN-alert-per-target rule. */
    fun givenAlert(vararg alerts: Alert) {
        alerts.forEach { store[it.uuid] = it }
    }

    fun givenReadFails() {
        readFails = true
    }

    fun givenWriteFails() {
        writeFails = true
    }

    fun storedAlert(uuid: UUID): Alert? = store[uuid]

    fun storedAlerts(): Collection<Alert> = store.values.toList()

    fun readsOf(status: AlertStatus?): Int = reads.count { it == status }

    /** Returns the alerts in insertion order; the port defines no order, so a test must not assert one. */
    override fun getAlerts(status: AlertStatus?): Either<GetAlertsFailure, Collection<Alert>> {
        reads += status
        return if (readFails) {
            AlertRepositoryError.left()
        } else {
            store.values.filter { status == null || it.lifecycle.status == status }.right()
        }
    }

    /** Returns [AlertAlreadyOpen] for a stored uuid too, as the adapter maps every duplicate key to it. */
    override fun create(alert: Alert): Either<AlertCreationFailure, Unit> = when {
        writeFails -> AlertRepositoryError.left()
        store.containsKey(alert.uuid) -> AlertAlreadyOpen.left()
        alert.lifecycle.status == AlertStatus.OPEN && openAlertExists(alert) -> AlertAlreadyOpen.left()
        else -> store.set(alert.uuid, alert).right()
    }

    /** Changes the lifecycle only, as the adapter updates the status and resolution columns only. */
    override fun resolve(alert: Alert): Either<AlertResolutionFailure, Unit> {
        val stored = store[alert.uuid]
        return when {
            writeFails || stored == null -> AlertRepositoryError.left()
            else -> store.set(alert.uuid, stored.copy(lifecycle = alert.lifecycle)).right()
        }
    }

    override fun updateLastNotifiedAt(uuid: UUID, at: Instant): Either<AlertNotificationTrackingFailure, Unit> {
        val stored = store[uuid]
        return when {
            writeFails || stored == null -> AlertRepositoryError.left()
            else -> store.set(uuid, stored.copy(lastNotifiedAt = at)).right()
        }
    }

    /**
     * Mirrors the partial unique index `uq_alert_open_per_target` on `(type, COALESCE(target, ''))`
     * where the status is OPEN: a target with no reference folds onto one key.
     */
    private fun openAlertExists(alert: Alert) = store.values.any {
        it.lifecycle.status == AlertStatus.OPEN &&
            it.type == alert.type &&
            (it.target.reference ?: "") == (alert.target.reference ?: "")
    }
}
