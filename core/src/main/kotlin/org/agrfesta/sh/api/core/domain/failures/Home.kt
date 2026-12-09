package org.agrfesta.sh.api.core.domain.failures

sealed interface GetHomeDashboardFailure

/** The areas of the home could not be read from storage. */
data object HomeDashboardStorageFailure : GetHomeDashboardFailure
