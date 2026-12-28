package org.agrfesta.sh.api.core.domain.failures

import java.util.UUID

/** Groups all causes of a failure creating a heating profile. */
sealed interface HeatingProfileCreationFailure

/** Groups all causes of a failure updating a heating profile. */
sealed interface HeatingProfileUpdateFailure

/** Groups all causes of a failure reading the heating profiles. */
sealed interface HeatingProfileRetrievalFailure

/** Groups all causes of a failure making an area follow a heating profile. */
sealed interface HeatingProfileAssignmentFailure

/** Groups all causes of a failure making an area follow no heating profile. */
sealed interface HeatingProfileRemovalFailure

/** Groups all causes of a failure reading which heating profile an area follows. */
sealed interface AreaHeatingProfileRetrievalFailure

/** Another heating profile has the same name, ignoring case. */
data object HeatingProfileNameConflict : HeatingProfileCreationFailure, HeatingProfileUpdateFailure

/** No heating profile has the id [missingProfileId]. */
data class HeatingProfileNotFound(val missingProfileId: UUID) :
    HeatingProfileAssignmentFailure,
    HeatingProfileUpdateFailure

/** The heating profiles could not be read from storage. */
data object HeatingProfileRetrievalStorageFailure : HeatingProfileRetrievalFailure

/** The profile that an area follows could not be removed from storage. */
data object HeatingProfileRemovalStorageFailure : HeatingProfileRemovalFailure

/** The profile that an area follows could not be read from storage. */
data object AreaHeatingProfileRetrievalStorageFailure : AreaHeatingProfileRetrievalFailure

data object HeatingProfileRepositoryError :
    HeatingProfileCreationFailure,
    HeatingProfileUpdateFailure,
    HeatingProfileAssignmentFailure
