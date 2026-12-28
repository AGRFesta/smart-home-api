package org.agrfesta.sh.api.core.application.ports.inbounds.heating

import arrow.core.Either
import org.agrfesta.sh.api.core.domain.failures.AreaHeatingProfileRetrievalFailure
import java.util.UUID

interface GetAreaHeatingProfileUseCase {

    /** @return the id of the profile that the area [areaId] follows, or `null` if it follows none. */
    fun execute(areaId: UUID): Either<AreaHeatingProfileRetrievalFailure, UUID?>
}
