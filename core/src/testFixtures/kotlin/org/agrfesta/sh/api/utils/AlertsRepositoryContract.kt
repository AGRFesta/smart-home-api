package org.agrfesta.sh.api.utils

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.application.ports.outbounds.alerts.AlertsRepository
import org.agrfesta.sh.api.core.domain.alerts.AlertLifecycle
import org.agrfesta.sh.api.core.domain.alerts.AlertStatus
import org.agrfesta.sh.api.core.domain.alerts.AlertTarget
import org.agrfesta.sh.api.core.domain.failures.AlertAlreadyOpen
import org.agrfesta.sh.api.core.domain.failures.AlertRepositoryError
import org.agrfesta.sh.api.domain.anAlert
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * Domain outcomes of [AlertsRepository], run on every implementation of the port.
 * Every test expects an empty repository at its start, and the contract does not clear it: each
 * implementing test class must return a new [sut] or clean the storage before each test.
 * The instants are truncated to microseconds, the precision of the `alert` table.
 * `docs/TDD_WORKFLOW.md` § Contract tests of a fake owns the rules of a contract test.
 */
abstract class AlertsRepositoryContract {

    protected abstract val sut: AlertsRepository

    private fun now(): Instant = Instant.now().truncatedTo(ChronoUnit.MICROS)

    // getAlerts()

    @Test
    fun `getAlerts() returns empty collection when no alerts exist`() {
        sut.getAlerts()
            .shouldBeRight()
            .shouldHaveSize(0)
    }

    @Test
    fun `getAlerts() filters by status`() {
        // Given
        val now = now()
        val openAlert = anAlert(lifecycle = AlertLifecycle.Open, openedAt = now)
        val resolvedAlert = anAlert(lifecycle = AlertLifecycle.Resolved(now), openedAt = now)
        sut.create(openAlert).shouldBeRight()
        sut.create(resolvedAlert).shouldBeRight()

        // When / Then
        withClue("getAlerts(OPEN) should return only the OPEN alert") {
            sut.getAlerts(AlertStatus.OPEN).shouldBeRight().shouldContainExactly(openAlert)
        }
        withClue("getAlerts(RESOLVED) should return only the RESOLVED alert") {
            sut.getAlerts(AlertStatus.RESOLVED).shouldBeRight().shouldContainExactly(resolvedAlert)
        }
        withClue("getAlerts() with no status should return every alert") {
            sut.getAlerts().shouldBeRight().shouldContainExactlyInAnyOrder(openAlert, resolvedAlert)
        }
    }

    // create()

    @Test
    fun `create() persists an alert retrievable via getAlerts()`() {
        // Given
        val alert = anAlert(
            lifecycle = AlertLifecycle.Open,
            openedAt = now(),
            details = "battery=10%"
        )

        // When
        sut.create(alert).shouldBeRight()

        // Then
        sut.getAlerts()
            .shouldBeRight()
            .shouldContainExactly(alert)
    }

    @Test
    fun `create() returns AlertAlreadyOpen when an OPEN alert already exists for the same type and target`() {
        // Given
        val target = AlertTarget.Device(UUID.randomUUID())
        val now = now()
        sut.create(anAlert(target = target, lifecycle = AlertLifecycle.Open, openedAt = now)).shouldBeRight()

        // When
        val result = sut.create(anAlert(target = target, lifecycle = AlertLifecycle.Open, openedAt = now))

        // Then
        result.shouldBeLeft().shouldBe(AlertAlreadyOpen)
    }

    @Test
    fun `create() returns AlertAlreadyOpen when an OPEN Global alert of the same type already exists`() {
        // Given
        val now = now()
        val first = anAlert(target = AlertTarget.Global, lifecycle = AlertLifecycle.Open, openedAt = now)
            .also { sut.create(it).shouldBeRight() }

        // When
        val result = sut.create(
            anAlert(type = first.type, target = AlertTarget.Global, lifecycle = AlertLifecycle.Open, openedAt = now)
        )

        // Then
        withClue("a second OPEN Global alert of the same type should be rejected, as Global has no reference") {
            result.shouldBeLeft().shouldBe(AlertAlreadyOpen)
        }
        sut.getAlerts().shouldBeRight().shouldContainExactly(first)
    }

    @Test
    fun `create() returns AlertAlreadyOpen and keeps the stored alert when the uuid already exists`() {
        // Given
        val now = now()
        val first = anAlert(lifecycle = AlertLifecycle.Resolved(now), openedAt = now)
            .also { sut.create(it).shouldBeRight() }
        val sameUuid = anAlert(uuid = first.uuid, lifecycle = AlertLifecycle.Resolved(now), openedAt = now)

        // When
        val result = sut.create(sameUuid)

        // Then
        withClue("creating an alert with a stored uuid should fail, not overwrite the stored alert") {
            result.shouldBeLeft().shouldBe(AlertAlreadyOpen)
        }
        sut.getAlerts().shouldBeRight().shouldContainExactly(first)
    }

    @Test
    fun `create() persists an OPEN alert when the alert with the same type and target is resolved`() {
        // Given
        val target = AlertTarget.Device(UUID.randomUUID())
        val now = now()
        val previous = anAlert(target = target, lifecycle = AlertLifecycle.Open, openedAt = now)
            .also { sut.create(it).shouldBeRight() }
        val resolved = previous.copy(lifecycle = AlertLifecycle.Resolved(now.plusSeconds(60)))
        sut.resolve(resolved).shouldBeRight()
        val reopened = anAlert(target = target, lifecycle = AlertLifecycle.Open, openedAt = now.plusSeconds(120))

        // When
        val result = sut.create(reopened)

        // Then
        withClue("a resolved alert should not block a new OPEN alert with the same type and target") {
            result.shouldBeRight()
        }
        sut.getAlerts().shouldBeRight().shouldContainExactlyInAnyOrder(resolved, reopened)
    }

    @Test
    fun `create() persists an OPEN alert with the same type as an OPEN alert of another target`() {
        // Given
        val now = now()
        val first = anAlert(target = AlertTarget.Device(UUID.randomUUID()), openedAt = now)
            .also { sut.create(it).shouldBeRight() }
        val second = anAlert(type = first.type, target = AlertTarget.Device(UUID.randomUUID()), openedAt = now)

        // When
        val result = sut.create(second)

        // Then
        withClue("the OPEN alert of another target should not block a new OPEN alert") {
            result.shouldBeRight()
        }
        sut.getAlerts(AlertStatus.OPEN).shouldBeRight().shouldContainExactlyInAnyOrder(first, second)
    }

    // resolve()

    @Test
    fun `resolve() marks a persisted OPEN alert as RESOLVED with its resolution instant`() {
        // Given
        val now = now()
        val openAlert = anAlert(lifecycle = AlertLifecycle.Open, openedAt = now)
        sut.create(openAlert).shouldBeRight()
        val resolved = openAlert.copy(lifecycle = AlertLifecycle.Resolved(now.plusSeconds(60)))

        // When
        sut.resolve(resolved).shouldBeRight()

        // Then
        sut.getAlerts()
            .shouldBeRight()
            .shouldContainExactly(resolved)
    }

    @Test
    fun `resolve() returns AlertRepositoryError when the alert does not exist`() {
        // Given an alert that was never persisted
        val ghost = anAlert(lifecycle = AlertLifecycle.Resolved(now()))

        // When / Then
        sut.resolve(ghost)
            .shouldBeLeft()
            .shouldBe(AlertRepositoryError)
    }

    // updateLastNotifiedAt()

    @Test
    fun `updateLastNotifiedAt() persists the instant retrievable via getAlerts()`() {
        // Given
        val alert = anAlert(lifecycle = AlertLifecycle.Open, openedAt = now())
        sut.create(alert).shouldBeRight()
        val notifiedAt = now()

        // When
        sut.updateLastNotifiedAt(alert.uuid, notifiedAt).shouldBeRight()

        // Then
        withClue("the persisted alert should carry the tracked last_notified_at") {
            sut.getAlerts()
                .shouldBeRight()
                .shouldContainExactly(alert.copy(lastNotifiedAt = notifiedAt))
        }
    }

    @Test
    fun `updateLastNotifiedAt() returns AlertRepositoryError when the alert does not exist`() {
        // Given an alert that was never persisted
        val ghostUuid = UUID.randomUUID()

        // When / Then
        withClue("tracking last_notified_at on a missing alert should be a typed failure, not a silent no-op") {
            sut.updateLastNotifiedAt(ghostUuid, now())
                .shouldBeLeft()
                .shouldBe(AlertRepositoryError)
        }
    }
}
