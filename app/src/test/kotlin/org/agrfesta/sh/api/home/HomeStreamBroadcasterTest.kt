package org.agrfesta.sh.api.home

import arrow.core.left
import arrow.core.right
import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.agrfesta.sh.api.controllers.HomeDashboardResponse
import org.agrfesta.sh.api.controllers.toResponse
import org.agrfesta.sh.api.core.application.ports.inbounds.home.GetHomeDashboardUseCase
import org.agrfesta.sh.api.core.application.readmodels.commons.FieldSuccess
import org.agrfesta.sh.api.core.application.readmodels.home.AreaDashboardView
import org.agrfesta.sh.api.core.application.readmodels.home.GlobalStateView
import org.agrfesta.sh.api.core.application.readmodels.home.HomeDashboardView
import org.agrfesta.sh.api.core.application.readmodels.home.MeasurementsView
import org.agrfesta.sh.api.core.domain.failures.GetHomeDashboardFailure
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.io.IOException
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit.SECONDS
import kotlin.concurrent.thread

class HomeStreamBroadcasterTest {
    private val getHomeDashboardUseCase: GetHomeDashboardUseCase = mockk()
    private val sseEmitterFactory: SseEmitterFactory = mockk()
    private val emitter: SseEmitter = mockk(relaxed = true)

    private val sut = HomeStreamBroadcaster(getHomeDashboardUseCase, sseEmitterFactory)

    private val aDashboard = aDashboardWith(heatingActive = false)

    private val logger = LoggerFactory.getLogger(HomeStreamBroadcaster::class.java) as Logger
    private val appender = ListAppender<ILoggingEvent>().apply { start() }

    init {
        logger.addAppender(appender)
    }

    @AfterEach
    fun tearDown() {
        sut.destroy()
        logger.detachAppender(appender)
    }

    // register() ///////////////////////////////////////////////////////////////////////////////////////////////////////

    @Test fun `register() sends the current home dashboard as the initial event`() {
        every { sseEmitterFactory.create() } returns emitter
        every { getHomeDashboardUseCase.execute() } returns aDashboard.right()

        sut.register()

        verify { emitter.send(any<SseEmitter.SseEventBuilder>()) }
    }

    @Test fun `register() closes the emitter gracefully when the initial dashboard fetch fails`() {
        every { sseEmitterFactory.create() } returns emitter
        every { getHomeDashboardUseCase.execute() } returns mockk<GetHomeDashboardFailure>().left()

        sut.register()

        verify { emitter.complete() }
        verify(exactly = 0) { emitter.send(any<SseEmitter.SseEventBuilder>()) }
    }

    @Test fun `register() does not add the emitter to the registry when the initial dashboard fetch fails`() {
        every { sseEmitterFactory.create() } returns emitter
        every { getHomeDashboardUseCase.execute() } returns mockk<GetHomeDashboardFailure>().left()
        sut.register()
        every { getHomeDashboardUseCase.execute() } returns aDashboard.right()

        refreshUntilALaterClientReceivesIt()

        verify(exactly = 0) { emitter.send(any<SseEmitter.SseEventBuilder>()) }
    }

    @Test fun `register() does not keep the emitter in the registry when the initial dashboard fetch throws`() {
        // Given
        every { sseEmitterFactory.create() } returns emitter
        every { getHomeDashboardUseCase.execute() } throws IllegalStateException("unexpected")
        shouldThrow<IllegalStateException> { sut.register() }
        every { getHomeDashboardUseCase.execute() } returns aDashboard.right()

        // When
        refreshUntilALaterClientReceivesIt()

        // Then
        verify(exactly = 0) { emitter.send(any<SseEmitter.SseEventBuilder>()) }
    }

    @Test fun `register() removes the emitter from the registry when the initial send throws`() {
        every { sseEmitterFactory.create() } returns emitter
        every { getHomeDashboardUseCase.execute() } returns aDashboard.right()
        every { emitter.send(any<SseEmitter.SseEventBuilder>()) } throws IOException("client gone")
        sut.register()
        clearMocks(emitter, answers = false)

        refreshUntilALaterClientReceivesIt()

        verify(exactly = 0) { emitter.send(any<SseEmitter.SseEventBuilder>()) }
    }

    @Test fun `register() removes the emitter from the registry when the onCompletion callback fires`() {
        val onCompletionSlot = slot<Runnable>()
        every { emitter.onCompletion(capture(onCompletionSlot)) } just Runs
        every { sseEmitterFactory.create() } returns emitter
        every { getHomeDashboardUseCase.execute() } returns aDashboard.right()
        sut.register()
        clearMocks(emitter, answers = false)

        onCompletionSlot.captured.run()

        refreshUntilALaterClientReceivesIt()
        verify(exactly = 0) { emitter.send(any<SseEmitter.SseEventBuilder>()) }
    }

    @Test fun `register() removes the emitter from the registry when the onTimeout callback fires`() {
        val onTimeoutSlot = slot<Runnable>()
        every { emitter.onTimeout(capture(onTimeoutSlot)) } just Runs
        every { sseEmitterFactory.create() } returns emitter
        every { getHomeDashboardUseCase.execute() } returns aDashboard.right()
        sut.register()
        clearMocks(emitter, answers = false)

        onTimeoutSlot.captured.run()

        refreshUntilALaterClientReceivesIt()
        verify(exactly = 0) { emitter.send(any<SseEmitter.SseEventBuilder>()) }
    }

    @Test fun `register() delivers a change that occurs while the initial dashboard is being read`() {
        // Given
        val connectedClient = RecordingEmitter()
        val newClient = RecordingEmitter()
        val changedDashboard = aDashboardWith(heatingActive = true)
        every { sseEmitterFactory.create() } returnsMany listOf(connectedClient, newClient)
        every { getHomeDashboardUseCase.execute() } returns aDashboard.right() andThenAnswer {
            // The change is already pushed to the connected client when the older dashboard is returned
            sut.onHomeStateRefresh()
            connectedClient.nextDashboard()
            aDashboard.right()
        } andThen changedDashboard.right()
        sut.register()
        connectedClient.nextDashboard()

        // When
        sut.register()

        // Then
        withClue("the new client should receive the initial dashboard, then the changed one") {
            newClient.nextDashboard() shouldBe aDashboard.toResponse()
            newClient.nextDashboard() shouldBe changedDashboard.toResponse()
        }
    }

    // onHomeStateRefresh() /////////////////////////////////////////////////////////////////////////////////////////////

    @Test fun `onHomeStateRefresh() broadcasts the dashboard to all registered emitters`() {
        val firstEmitter: SseEmitter = mockk(relaxed = true)
        val secondEmitter: SseEmitter = mockk(relaxed = true)
        every { sseEmitterFactory.create() } returnsMany listOf(firstEmitter, secondEmitter)
        every { getHomeDashboardUseCase.execute() } returns aDashboard.right()
        sut.register()
        sut.register()
        clearMocks(firstEmitter, secondEmitter, answers = false)

        sut.onHomeStateRefresh()

        verify(timeout = 5000) { firstEmitter.send(any<SseEmitter.SseEventBuilder>()) }
        verify(timeout = 5000) { secondEmitter.send(any<SseEmitter.SseEventBuilder>()) }
    }

    @Test fun `onHomeStateRefresh() does not send anything when dashboard retrieval fails`() {
        val client = RecordingEmitter()
        val nextDashboard = aDashboardWith(heatingActive = true)
        every { sseEmitterFactory.create() } returns client
        every { getHomeDashboardUseCase.execute() } returnsMany listOf(
            aDashboard.right(),
            mockk<GetHomeDashboardFailure>().left(),
            nextDashboard.right()
        )
        sut.register()

        sut.onHomeStateRefresh()
        sut.onHomeStateRefresh()

        withClue("the client should receive the initial dashboard, then only the one read after the failure") {
            client.nextDashboard() shouldBe aDashboard.toResponse()
            client.nextDashboard() shouldBe nextDashboard.toResponse()
        }
    }

    @Test fun `onHomeStateRefresh() keeps broadcasting to healthy emitters and drops the broken one`() {
        val brokenEmitter: SseEmitter = mockk(relaxed = true)
        val healthyEmitter: SseEmitter = mockk(relaxed = true)
        every { sseEmitterFactory.create() } returnsMany listOf(brokenEmitter, healthyEmitter)
        every { getHomeDashboardUseCase.execute() } returns aDashboard.right()
        sut.register()
        sut.register()
        clearMocks(brokenEmitter, healthyEmitter, answers = false)
        every { brokenEmitter.send(any<SseEmitter.SseEventBuilder>()) } throws IOException("client gone")

        sut.onHomeStateRefresh()
        sut.onHomeStateRefresh()

        verify(timeout = 5000, exactly = 2) { healthyEmitter.send(any<SseEmitter.SseEventBuilder>()) }
        verify(exactly = 1) { brokenEmitter.send(any<SseEmitter.SseEventBuilder>()) }
    }

    @Test fun `onHomeStateRefresh() returns while the send to a client is still blocked`() {
        // Given
        val releaseSend = givenARegisteredClientWhoseSendBlocks()

        // When
        val returnedBeforeTheSendEnds = returnsWithinTwoSeconds {
            sut.onHomeStateRefresh()
        }
        releaseSend.countDown()

        // Then
        withClue("the refresh should return before the blocked send ends") {
            returnedBeforeTheSendEnds shouldBe true
        }
    }

    @Test fun `onHomeStateRefresh() logs an exception of the dashboard retrieval and pushes the next change`() {
        // Given
        val client = RecordingEmitter()
        val nextDashboard = aDashboardWith(heatingActive = true)
        every { sseEmitterFactory.create() } returns client
        every { getHomeDashboardUseCase.execute() } returns
            aDashboard.right() andThenThrows IllegalStateException("unexpected") andThen nextDashboard.right()
        sut.register()
        client.nextDashboard()

        // When
        sut.onHomeStateRefresh()
        sut.onHomeStateRefresh()

        // Then
        withClue("the client should receive the dashboard of the change after the exception") {
            client.nextDashboard() shouldBe nextDashboard.toResponse()
        }
        withClue("the exception should be logged as one error that carries it") {
            appender.list.count {
                it.level == Level.ERROR && it.throwableProxy?.message == "unexpected"
            } shouldBe 1
        }
    }

    @Test fun `onHomeStateRefresh() does not throw when the application is stopping`() {
        // Given
        sut.destroy()

        // When / Then
        withClue("the operation that changed the home state should not receive an exception") {
            shouldNotThrowAny { sut.onHomeStateRefresh() }
        }
    }

    @Test fun `onHomeStateRefresh() sends last the dashboard with both changes when the first read is slow`() {
        // Given
        val client = RecordingEmitter()
        val newArea = AreaDashboardView(
            id = UUID.randomUUID(),
            name = "Living Room",
            measurements = MeasurementsView(heating = null, humidity = null),
            activeAlerts = FieldSuccess(emptySet())
        )
        val initial = aDashboardWith(heatingActive = true)
        val afterTheNewArea = aDashboardWith(heatingActive = true, areas = listOf(newArea))
        val afterBothChanges = aDashboardWith(heatingActive = false, areas = listOf(newArea))
        val firstReadStarted = CountDownLatch(1)
        val releaseFirstRead = CountDownLatch(1)
        every { sseEmitterFactory.create() } returns client
        every { getHomeDashboardUseCase.execute() } returns initial.right() andThenAnswer {
            firstReadStarted.countDown()
            releaseFirstRead.await(5, SECONDS)
            afterTheNewArea.right()
        } andThen afterBothChanges.right()
        sut.register()
        client.nextDashboard()

        // When
        thread(isDaemon = true) { sut.onHomeStateRefresh() }
        firstReadStarted.await(5, SECONDS)
        sut.onHomeStateRefresh()
        releaseFirstRead.countDown()

        // Then
        withClue("the dashboard with both changes should be the last one received") {
            client.nextDashboard() shouldBe afterTheNewArea.toResponse()
            client.nextDashboard() shouldBe afterBothChanges.toResponse()
        }
    }

    // keepAlive() //////////////////////////////////////////////////////////////////////////////////////////////////////

    @Test fun `keepAlive() sends a keep-alive comment to every registered emitter`() {
        every { sseEmitterFactory.create() } returns emitter
        every { getHomeDashboardUseCase.execute() } returns aDashboard.right()
        sut.register()
        clearMocks(emitter, answers = false)

        sut.keepAlive()

        verify(timeout = 5000, exactly = 1) { emitter.send(any<SseEmitter.SseEventBuilder>()) }
    }

    @Test fun `keepAlive() drops emitters whose keep-alive send fails`() {
        val brokenEmitter: SseEmitter = mockk(relaxed = true)
        val healthyEmitter: SseEmitter = mockk(relaxed = true)
        every { sseEmitterFactory.create() } returnsMany listOf(brokenEmitter, healthyEmitter)
        every { getHomeDashboardUseCase.execute() } returns aDashboard.right()
        sut.register()
        sut.register()
        clearMocks(brokenEmitter, healthyEmitter, answers = false)
        every { brokenEmitter.send(any<SseEmitter.SseEventBuilder>()) } throws IOException("client gone")

        sut.keepAlive()
        sut.keepAlive()

        verify(timeout = 5000, exactly = 2) { healthyEmitter.send(any<SseEmitter.SseEventBuilder>()) }
        verify(exactly = 1) { brokenEmitter.send(any<SseEmitter.SseEventBuilder>()) }
    }

    @Test fun `keepAlive() returns while the send to a client is still blocked`() {
        // Given
        val releaseSend = givenARegisteredClientWhoseSendBlocks()

        // When
        val returnedBeforeTheSendEnds = returnsWithinTwoSeconds { sut.keepAlive() }
        releaseSend.countDown()

        // Then
        withClue("the keep-alive should return before the blocked send ends") {
            returnedBeforeTheSendEnds shouldBe true
        }
    }

    // //////////////////////////////////////////////////////////////////////////////////////////////////////////////////

    /** Registers a client that receives the initial dashboard; every later send blocks until the latch is released. */
    private fun givenARegisteredClientWhoseSendBlocks(): CountDownLatch {
        every { sseEmitterFactory.create() } returns emitter
        every { getHomeDashboardUseCase.execute() } returns aDashboard.right()
        sut.register()
        val releaseSend = CountDownLatch(1)
        every { emitter.send(any<SseEmitter.SseEventBuilder>()) } answers { releaseSend.await(10, SECONDS) }
        return releaseSend
    }

    private fun returnsWithinTwoSeconds(call: () -> Unit): Boolean {
        val returned = CountDownLatch(1)
        thread(isDaemon = true) {
            call()
            returned.countDown()
        }
        return returned.await(2, SECONDS)
    }

    /**
     * Registers one more client, refreshes the stream and waits until that client receives the refresh. Clients are
     * served in registration order, so the refresh has then passed every client registered before it.
     */
    private fun refreshUntilALaterClientReceivesIt() {
        val laterClient = RecordingEmitter()
        every { sseEmitterFactory.create() } returns laterClient
        sut.register()
        laterClient.nextDashboard()

        sut.onHomeStateRefresh()

        laterClient.nextDashboard()
    }

    private fun aDashboardWith(heatingActive: Boolean, areas: List<AreaDashboardView> = emptyList()) =
        HomeDashboardView(
            globalState = GlobalStateView(heatingActive = FieldSuccess(heatingActive)),
            areas = areas
        )

    /** A connected client that records the dashboards it receives. */
    private class RecordingEmitter : SseEmitter() {
        private val dashboards = LinkedBlockingQueue<HomeDashboardResponse>()

        override fun send(builder: SseEventBuilder) {
            builder.build().map { it.data }.filterIsInstance<HomeDashboardResponse>().forEach(dashboards::put)
        }

        /** The next dashboard received, in order; fails when none arrives within five seconds. */
        fun nextDashboard(): HomeDashboardResponse =
            withClue("the client should receive a dashboard") { dashboards.poll(5, SECONDS).shouldNotBeNull() }
    }
}
