package org.agrfesta.sh.api.core.application.ports.inbounds.heating

import arrow.core.Either
import org.agrfesta.sh.api.core.application.readmodels.heating.HeatingProfileView
import org.agrfesta.sh.api.core.domain.areas.TemperatureInterval
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileCreationFailure
import org.agrfesta.sh.api.core.domain.heating.HeatingProfileName

interface CreateHeatingProfileUseCase {

    fun execute(
        name: HeatingProfileName,
        defaultTemperature: Temperature,
        intervals: Collection<TemperatureInterval>
    ): Either<HeatingProfileCreationFailure, HeatingProfileView>
}
