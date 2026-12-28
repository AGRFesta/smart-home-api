package org.agrfesta.sh.api.core.domain.failures

import java.util.UUID

/** Groups all causes of a failure creating a heating profile. */
sealed interface HeatingProfileCreationFailure

/** Groups all causes of a failure updating a heating profile. */
sealed interface HeatingProfileUpdateFailure

/** Groups all causes of a failure deleting a heating profile. */
sealed interface HeatingProfileDeletionFailure

/** Groups the outcomes of the storage when it does not delete a heating profile. */
sealed interface StoredHeatingProfileDeletionFailure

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
    HeatingProfileUpdateFailure,
    HeatingProfileDeletionFailure,
    StoredHeatingProfileDeletionFailure

/** At least one area follows the heating profile. */
data object HeatingProfileInUse : StoredHeatingProfileDeletionFailure

/**
 * The heating profile is not deleted, because an area follows it. [areaNames] holds the names of the areas,
 * sorted ignoring case. It is empty when the last area stopped following the profile during the request.
 */
data class HeatingProfileFollowedByAreas(val areaNames: List<String>) : HeatingProfileDeletionFailure

/** The heating profiles could not be read from storage. */
data object HeatingProfileRetrievalStorageFailure : HeatingProfileRetrievalFailure

/** The heating profile could not be deleted, or the areas that follow it could not be read from storage. */
data object HeatingProfileDeletionStorageFailure : HeatingProfileDeletionFailure

/** The profile that an area follows could not be removed from storage. */
data object HeatingProfileRemovalStorageFailure : HeatingProfileRemovalFailure

/** The profile that an area follows could not be read from storage. */
data object AreaHeatingProfileRetrievalStorageFailure : AreaHeatingProfileRetrievalFailure

data object HeatingProfileRepositoryError :
    HeatingProfileCreationFailure,
    HeatingProfileUpdateFailure,
    HeatingProfileAssignmentFailure,
    StoredHeatingProfileDeletionFailure
