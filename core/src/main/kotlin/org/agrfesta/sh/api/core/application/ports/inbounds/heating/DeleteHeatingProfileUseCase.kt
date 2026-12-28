package org.agrfesta.sh.api.core.application.ports.inbounds.heating

import arrow.core.Either
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileDeletionFailure
import java.util.UUID

interface DeleteHeatingProfileUseCase {

    /** Deletes the profile [profileId], unless an area follows it. */
    fun execute(profileId: UUID): Either<HeatingProfileDeletionFailure, Unit>
}
