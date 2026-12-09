package org.agrfesta.sh.api.core.domain.failures

/**
 * Groups all causes of a failure switching heating on or off.
 */
sealed interface SetHeatingEnabledFailure

/** The heating.enabled flag could not be saved. */
data object HeatingEnabledStorageFailure : SetHeatingEnabledFailure
