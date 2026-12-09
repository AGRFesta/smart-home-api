package org.agrfesta.sh.api.core.domain.failures

/**
 * Groups all causes of a failure evaluating the heating state.
 */
sealed interface EvaluateHeatingStateFailure

/**
 * Whether heating is enabled could not be read from the heating settings: it is unknown whether heating
 * should be driven.
 */
data object HeatingFlagUnavailable : EvaluateHeatingStateFailure

/** The device registry could not be fetched: no heater can be resolved. */
data object DevicesUnavailable : EvaluateHeatingStateFailure, SetHeatingEnabledFailure

/** The areas with their assigned devices could not be fetched: nothing can be evaluated. */
data object AreasUnavailable : EvaluateHeatingStateFailure
