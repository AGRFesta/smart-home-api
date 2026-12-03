package org.agrfesta.sh.api.heating

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.EvaluateHeatingStateUseCase
import org.agrfesta.sh.api.core.domain.failures.ActuatorOperationFailure
import org.agrfesta.sh.api.core.domain.failures.EvaluateHeatingStateFailure
import org.agrfesta.sh.api.core.domain.failures.HeatingFlagUnavailable
import org.agrfesta.sh.api.core.domain.heating.ActuationOutcome
import org.agrfesta.sh.api.core.domain.heating.HeaterActionOutcome
import org.agrfesta.sh.api.core.domain.heating.HeaterCommand
import org.agrfesta.sh.api.core.domain.heating.HeatingEvaluationReport
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS
import kotlin.concurrent.thread

class BackgroundHeatingEvaluationRequesterTest {
    private val evaluateHeatingState: EvaluateHeatingStateUseCase = mockk()
    private val sut = BackgroundHeatingEvaluationRequester(evaluateHeatingState)
    private val nextEvaluated = CountDownLatch(1)

    private val logger = LoggerFactory.getLogger(BackgroundHeatingEvaluationRequester::class.java) as Logger
    private val appender = ListAppender<ILoggingEvent>().apply { start() }

    init {
        logger.addAppender(appender)
    }

    @AfterEach
    fun tearDown() {
        sut.destroy()
        logger.detachAppender(appender)
    }

    @Test fun `request() executes a heating evaluation`() {
        // Given
        val evaluated = CountDownLatch(1)
        every { evaluateHeatingState.execute() } answers {
            evaluated.countDown()
            HeatingEvaluationReport.Skipped.right()
        }

        // When
        sut.request()

        // Then
        withClue("the request should execute a heating evaluation") {
            evaluated.await(5, SECONDS) shouldBe true
        }
    }

    @Test fun `request() returns while the evaluation is still in progress`() {
        // Given
        val releaseEvaluation = CountDownLatch(1)
        every { evaluateHeatingState.execute() } answers {
            releaseEvaluation.await(5, SECONDS)
            HeatingEvaluationReport.Skipped.right()
        }
        val returned = CountDownLatch(1)

        // When
        thread {
            sut.request()
            returned.countDown()
        }

        // Then
        val returnedBeforeTheEvaluationEnds = returned.await(2, SECONDS)
        releaseEvaluation.countDown()
        withClue("the request should return before the evaluation ends") {
            returnedBeforeTheEvaluationEnds shouldBe true
        }
    }

    @Test fun `request() logs the failure when the evaluation returns Left`() {
        // Given
        givenFirstEvaluation { HeatingFlagUnavailable.left() }

        // When
        sut.request()
        awaitNextEvaluation()

        // Then
        withClue("a failed evaluation should be logged as one error that names the failure") {
            errorsContaining("HeatingFlagUnavailable") shouldBe 1
        }
    }

    @Test fun `request() logs an error for the heater whose command failed`() {
        // Given
        val failure = object : ActuatorOperationFailure {}
        val failedHeaterId = UUID.randomUUID()
        givenFirstEvaluation {
            HeatingEvaluationReport.Evaluated(
                listOf(HeaterActionOutcome(failedHeaterId, HeaterCommand.ON, ActuationOutcome.Failed(failure)))
            ).right()
        }

        // When
        sut.request()
        awaitNextEvaluation()

        // Then
        withClue("a failed command should be logged as one error that names the heater") {
            errorsContaining(failedHeaterId.toString()) shouldBe 1
        }
    }

    @Test fun `request() logs an exception of the evaluation and executes the next request`() {
        // Given
        givenFirstEvaluation { throw IllegalStateException("unexpected") }

        // When
        sut.request()
        awaitNextEvaluation()

        // Then
        withClue("an exception of the evaluation should be logged as one error that carries it") {
            appender.list.count {
                it.level == Level.ERROR && it.throwableProxy?.message == "unexpected"
            } shouldBe 1
        }
    }

    /** The first evaluation runs [first]; the next one is skipped, and [nextEvaluated] records it. */
    private fun givenFirstEvaluation(
        first: () -> Either<EvaluateHeatingStateFailure, HeatingEvaluationReport>
    ) {
        every { evaluateHeatingState.execute() } answers { first() } andThenAnswer {
            nextEvaluated.countDown()
            HeatingEvaluationReport.Skipped.right()
        }
    }

    /** Requests one more evaluation and waits for it: the evaluation before it has then ended. */
    private fun awaitNextEvaluation() {
        sut.request()
        withClue("the next request should execute an evaluation") {
            nextEvaluated.await(5, SECONDS) shouldBe true
        }
    }

    private fun errorsContaining(text: String): Int =
        appender.list.count { it.level == Level.ERROR && it.formattedMessage.contains(text) }
}
