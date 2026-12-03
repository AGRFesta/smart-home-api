package org.agrfesta.sh.api.core.application.ports.outbounds.heating

/**
 * Outbound port requesting a heating evaluation as soon as possible, without waiting for the scheduled one.
 *
 * Callers invoke it after a successful change that affects heating.
 */
interface HeatingEvaluationRequester {

    /**
     * Requests one heating evaluation. It returns without waiting for the evaluation and never reports its outcome.
     * The evaluation starts after the request, so it reads every change saved before the call.
     */
    fun request()
}
