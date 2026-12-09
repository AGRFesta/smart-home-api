package org.agrfesta.sh.api.core.application.usecases.heating

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import io.mockk.verify
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingEvaluationRequester
import org.agrfesta.sh.api.core.application.ports.outbounds.home.HomeStateRefreshPublisher
import org.agrfesta.sh.api.core.domain.failures.HeatingStrategyStorageFailure
import org.agrfesta.sh.api.core.domain.heating.SharedHeatingStrategy.COMFORT
import org.agrfesta.sh.api.core.domain.heating.SharedHeatingStrategy.ECONOMY
import org.agrfesta.sh.api.utils.FakeHeatingSettingsRepository
import org.junit.jupiter.api.Test

class SetHeatingStrategyServiceTest {
    private val heatingSettings = FakeHeatingSettingsRepository()
    private val homeStateRefreshPublisher: HomeStateRefreshPublisher = mockk(relaxUnitFun = true)
    private val heatingEvaluationRequester: HeatingEvaluationRequester = mockk(relaxUnitFun = true)
    private val sut = SetHeatingStrategyService(
        heatingSettings,
        homeStateRefreshPublisher,
        heatingEvaluationRequester
    )

    @Test fun `execute() requests a heating evaluation after saving the strategy`() {
        // Given
        heatingSettings.givenStrategy(ECONOMY)

        // When
        sut.execute(COMFORT)

        // Then
        verify(exactly = 1) { heatingEvaluationRequester.request() }
    }

    @Test fun `execute() requests no heating evaluation when the strategy cannot be saved`() {
        // Given
        heatingSettings.givenStrategy(ECONOMY)
        heatingSettings.givenWriteFails()

        // When
        val result = sut.execute(COMFORT)

        // Then
        result.shouldBeLeft() shouldBe HeatingStrategyStorageFailure
        verify(exactly = 0) { heatingEvaluationRequester.request() }
    }

    @Test fun `execute() saves COMFORT when the strategy is COMFORT`() {
        // Given
        heatingSettings.givenStrategy(ECONOMY)

        // When
        val result = sut.execute(COMFORT)

        // Then
        result.shouldBeRight()
        withClue("the heating strategy should be saved as COMFORT") {
            heatingSettings.storedStrategy() shouldBe COMFORT
        }
    }

    @Test fun `execute() saves ECONOMY when the strategy is ECONOMY`() {
        // Given
        heatingSettings.givenStrategy(COMFORT)

        // When
        val result = sut.execute(ECONOMY)

        // Then
        result.shouldBeRight()
        withClue("the heating strategy should be saved as ECONOMY") {
            heatingSettings.storedStrategy() shouldBe ECONOMY
        }
    }

    @Test fun `execute() publishes a home state refresh after saving the strategy`() {
        // Given
        heatingSettings.givenStrategy(ECONOMY)

        // When
        sut.execute(COMFORT)

        // Then
        verify { homeStateRefreshPublisher.publish() }
    }

    @Test fun `execute() returns HeatingStrategyStorageFailure and keeps the strategy when the save fails`() {
        // Given
        heatingSettings.givenStrategy(ECONOMY)
        heatingSettings.givenWriteFails()

        // When
        val result = sut.execute(COMFORT)

        // Then
        result.shouldBeLeft() shouldBe HeatingStrategyStorageFailure
        withClue("the heating strategy should keep its previous value when the save fails") {
            heatingSettings.storedStrategy() shouldBe ECONOMY
        }
        withClue("connected clients should receive no update when nothing changed") {
            verify(exactly = 0) { homeStateRefreshPublisher.publish() }
        }
    }
}
