package org.agrfesta.sh.api.core.application.ports.inbounds.heating

import arrow.core.Either
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileAssignmentFailure
import java.util.UUID

interface AssignHeatingProfileToAreaUseCase {

    /** Makes the area [areaId] follow the profile [profileId], in place of the profile it follows, if any. */
    fun execute(areaId: UUID, profileId: UUID): Either<HeatingProfileAssignmentFailure, Unit>
}
