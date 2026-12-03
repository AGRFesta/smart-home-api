package org.agrfesta.sh.api.heating

import org.agrfesta.sh.api.core.application.ports.inbounds.heating.EvaluateHeatingStateUseCase
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingEvaluationRequester
import org.agrfesta.sh.api.utils.LoggerDelegate
import org.springframework.beans.factory.DisposableBean
import org.springframework.stereotype.Component
import java.util.concurrent.Executors

/**
 * Outbound adapter running each requested heating evaluation, one at a time, on its own thread. The requests live in
 * memory: the ones still waiting when the application stops are lost.
 */
@Component
class BackgroundHeatingEvaluationRequester(
    private val evaluateHeatingState: EvaluateHeatingStateUseCase
) : HeatingEvaluationRequester, DisposableBean {

    private val logger by LoggerDelegate()

    private val executor = Executors.newSingleThreadExecutor { task ->
        Thread(task, "heating-evaluation").apply { isDaemon = true }
    }

    override fun request() {
        executor.execute(::evaluate)
    }

    override fun destroy() {
        executor.shutdownNow()
    }

    /** Nothing receives the outcome of the evaluation, so every failure is logged here, an exception included. */
    @Suppress("TooGenericExceptionCaught")
    private fun evaluate() {
        try {
            logger.logFailuresOf(evaluateHeatingState.execute())
        } catch (e: Exception) {
            logger.error("Heating evaluation threw instead of returning a failure", e)
        }
    }
}
