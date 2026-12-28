package org.agrfesta.sh.api.core.application.ports.inbounds.heating

import arrow.core.Either
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileRemovalFailure
import java.util.UUID

interface RemoveHeatingProfileFromAreaUseCase {

    /** Makes the area [areaId] follow no profile. Succeeds when the area follows none already. */
    fun execute(areaId: UUID): Either<HeatingProfileRemovalFailure, Unit>
}
