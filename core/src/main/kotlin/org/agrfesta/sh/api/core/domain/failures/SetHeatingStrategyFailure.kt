package org.agrfesta.sh.api.core.domain.failures

/**
 * Groups all causes of a failure setting the shared heating strategy.
 */
sealed interface SetHeatingStrategyFailure

/** The heating strategy could not be saved. */
data object HeatingStrategyStorageFailure : SetHeatingStrategyFailure
