package org.agrfesta.sh.api.home

import org.agrfesta.sh.api.controllers.toResponse
import org.agrfesta.sh.api.core.application.ports.inbounds.home.GetHomeDashboardUseCase
import org.agrfesta.sh.api.utils.LoggerDelegate
import org.springframework.beans.factory.DisposableBean
import org.springframework.context.event.EventListener
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit.MILLISECONDS

/**
 * Inbound adapter broadcasting the home dashboard to connected SSE clients.
 *
 * On registration, it pushes the current state immediately; on each [HomeStateRefreshEvent] it re-fetches the dashboard
 * and broadcasts it to every connected client, dropping emitters whose client has disconnected.
 */
@Component
class HomeStreamBroadcaster(
    private val getHomeDashboardUseCase: GetHomeDashboardUseCase,
    private val sseEmitterFactory: SseEmitterFactory
) : DisposableBean {
    private val logger by LoggerDelegate()

    private val emitters = CopyOnWriteArrayList<SseEmitter>()

    /**
     * One thread, so that a dashboard read later is also sent later. A task submitted while the application stops is
     * discarded: a rejection would reach the operation that changed the home state.
     */
    private val executor = ThreadPoolExecutor(
        1,
        1,
        0L,
        MILLISECONDS,
        LinkedBlockingQueue(),
        { task -> Thread(task, "home-stream").apply { isDaemon = true } },
        ThreadPoolExecutor.DiscardPolicy()
    )

    /**
     * Registers a new SSE connection and immediately sends the current home dashboard as the initial event.
     */
    @Suppress("TooGenericExceptionCaught")
    fun register(): SseEmitter {
        val emitter = sseEmitterFactory.create()
        emitter.onCompletion { emitters.remove(emitter) }
        emitter.onTimeout { emitters.remove(emitter) }
        // Added before the read, so that a change during the read is broadcast to this client too. The lock makes that
        // broadcast wait for the initial event.
        synchronized(emitter) {
            emitters.add(emitter)
            val initialDashboard = try {
                getHomeDashboardUseCase.execute()
            } catch (e: Exception) {
                emitters.remove(emitter)
                throw e
            }
            initialDashboard.fold(
                ifLeft = {
                    emitters.remove(emitter)
                    emitter.complete()
                },
                ifRight = { dashboard ->
                    try {
                        emitter.send(SseEmitter.event().data(dashboard.toResponse()))
                    } catch (_: Exception) {
                        emitters.remove(emitter)
                    }
                }
            )
        }
        return emitter
    }

    /**
     * Re-fetches the dashboard and broadcasts it to every connected client.
     */
    @EventListener(HomeStateRefreshEvent::class)
    fun onHomeStateRefresh() {
        executor.execute(::refresh)
    }

    /** Nothing receives the outcome of the refresh, so an exception is logged here. */
    @Suppress("TooGenericExceptionCaught")
    private fun refresh() {
        try {
            getHomeDashboardUseCase.execute().onRight { dashboard ->
                broadcast(SseEmitter.event().data(dashboard.toResponse()))
            }
        } catch (e: Exception) {
            logger.error("Home stream refresh threw instead of returning a failure", e)
        }
    }

    override fun destroy() {
        executor.shutdownNow()
    }

    /**
     * Emits a comment-only keep-alive event to every connected client so idle connections are not closed by proxies.
     */
    @Scheduled(fixedRateString = "\${home.stream.keep-alive-ms:30000}")
    fun keepAlive() {
        executor.execute { broadcast(SseEmitter.event().comment("ping")) }
    }

    /**
     * Sends [event] to every connected emitter, dropping any whose client has disconnected.
     */
    private fun broadcast(event: SseEmitter.SseEventBuilder) {
        emitters.forEach { emitter ->
            try {
                synchronized(emitter) {
                    emitter.send(event)
                }
            } catch (_: Exception) {
                emitters.remove(emitter)
            }
        }
    }
}
