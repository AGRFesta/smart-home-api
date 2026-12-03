package org.agrfesta.sh.api.heating

import arrow.core.Either
import org.agrfesta.sh.api.core.domain.failures.EvaluateHeatingStateFailure
import org.agrfesta.sh.api.core.domain.heating.ActuationOutcome
import org.agrfesta.sh.api.core.domain.heating.HeatingEvaluationReport
import org.slf4j.Logger

/** Logs one error when the evaluation failed, or one error per heater whose command failed. */
internal fun Logger.logFailuresOf(evaluation: Either<EvaluateHeatingStateFailure, HeatingEvaluationReport>) {
    evaluation.fold(
        ifLeft = { error("Heating evaluation failed: $it") },
        ifRight = ::logFailedActuations
    )
}

private fun Logger.logFailedActuations(report: HeatingEvaluationReport) {
    when (report) {
        is HeatingEvaluationReport.Evaluated -> report.heaters.forEach { heater ->
            val outcome = heater.outcome
            if (outcome is ActuationOutcome.Failed) {
                error("Heater '${heater.heaterId}' failed to actuate ${heater.command}: ${outcome.cause}")
            }
        }
        HeatingEvaluationReport.Skipped -> Unit
    }
}
