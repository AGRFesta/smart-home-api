package org.agrfesta.sh.api.core.application.ports.inbounds.heating

import arrow.core.Either
import org.agrfesta.sh.api.core.application.readmodels.heating.HeatingProfileView
import org.agrfesta.sh.api.core.domain.areas.TemperatureInterval
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileUpdateFailure
import org.agrfesta.sh.api.core.domain.heating.HeatingProfileName
import java.util.UUID

interface UpdateHeatingProfileUseCase {

    /** Replaces the whole profile [profileId], for every area that follows it, and returns the new one. */
    fun execute(
        profileId: UUID,
        name: HeatingProfileName,
        defaultTemperature: Temperature,
        intervals: Collection<TemperatureInterval>
    ): Either<HeatingProfileUpdateFailure, HeatingProfileView>
}
