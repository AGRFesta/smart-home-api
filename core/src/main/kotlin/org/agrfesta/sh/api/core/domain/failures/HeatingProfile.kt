package org.agrfesta.sh.api.core.domain.failures

/** Groups all causes of a failure creating a heating profile. */
sealed interface HeatingProfileCreationFailure

/** Groups all causes of a failure reading the heating profiles. */
sealed interface HeatingProfileRetrievalFailure

/** Another heating profile has the same name, ignoring case. */
data object HeatingProfileNameConflict : HeatingProfileCreationFailure

/** The heating profiles could not be read from storage. */
data object HeatingProfileRetrievalStorageFailure : HeatingProfileRetrievalFailure

data object HeatingProfileRepositoryError : HeatingProfileCreationFailure
