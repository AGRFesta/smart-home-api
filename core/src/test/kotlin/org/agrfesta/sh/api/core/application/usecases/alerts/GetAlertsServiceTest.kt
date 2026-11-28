package org.agrfesta.sh.api.core.application.usecases.alerts

import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.property.Arb
import io.kotest.property.arbitrary.enum
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.agrfesta.sh.api.core.domain.alerts.AlertLifecycle
import org.agrfesta.sh.api.core.domain.alerts.AlertStatus
import org.agrfesta.sh.api.domain.anAlert
import org.agrfesta.sh.api.utils.FakeAlertsRepository
import org.agrfesta.test.annotations.PropertyBasedTest
import org.agrfesta.test.property.pbtConfig
import org.junit.jupiter.api.Test
import java.time.Instant

class GetAlertsServiceTest {
    private val alertsRepository = FakeAlertsRepository()

    private val sut = GetAlertsService(alertsRepository)

    @Test
    fun `execute() defaults to the OPEN alerts when no status is given`() {
        // Given
        val openAlerts = listOf(anAlert(), anAlert())
        alertsRepository.givenAlert(*openAlerts.toTypedArray())
        alertsRepository.givenAlert(anAlert(lifecycle = AlertLifecycle.Resolved(Instant.now())))

        // When
        val result = sut.execute().shouldBeRight()

        // Then
        withClue("with no status the result should hold the OPEN alerts only") {
            result.shouldContainExactlyInAnyOrder(openAlerts)
        }
    }

    @PropertyBasedTest
    @Test
    fun `execute() forwards any given status to the repository`() {
        runBlocking {
            checkAll(pbtConfig, Arb.enum<AlertStatus>()) { status ->
                // Given
                val openAlert = anAlert(lifecycle = AlertLifecycle.Open)
                val resolvedAlert = anAlert(lifecycle = AlertLifecycle.Resolved(Instant.now()))
                val repository = FakeAlertsRepository().apply { givenAlert(openAlert, resolvedAlert) }
                val expected = when (status) {
                    AlertStatus.OPEN -> openAlert
                    AlertStatus.RESOLVED -> resolvedAlert
                }

                // When
                val result = GetAlertsService(repository).execute(status).shouldBeRight()

                // Then
                withClue("the result should hold the alerts with status $status only") {
                    result.shouldContainExactly(expected)
                }
            }
        }
    }
}
