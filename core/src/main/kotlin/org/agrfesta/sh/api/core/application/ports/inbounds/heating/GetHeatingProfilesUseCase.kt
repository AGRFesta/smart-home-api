package org.agrfesta.sh.api.core.application.ports.inbounds.heating

import arrow.core.Either
import org.agrfesta.sh.api.core.application.readmodels.heating.HeatingProfileView
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileRetrievalFailure

interface GetHeatingProfilesUseCase {

    /** Returns every heating profile, sorted by name ignoring case. */
    fun execute(): Either<HeatingProfileRetrievalFailure, List<HeatingProfileView>>
}
