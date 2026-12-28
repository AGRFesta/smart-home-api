package org.agrfesta.sh.api.domain

import org.agrfesta.sh.api.core.domain.areas.TemperatureInterval
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.heating.HeatingProfile
import org.agrfesta.sh.api.core.domain.heating.HeatingProfileName
import org.agrfesta.test.mothers.aRandomUniqueString
import java.util.UUID

fun aHeatingProfile(
    uuid: UUID = UUID.randomUUID(),
    name: String = aRandomUniqueString(),
    defaultTemperature: Temperature = aScheduleTemperature(),
    intervals: Set<TemperatureInterval> = emptySet()
) = HeatingProfile(uuid, HeatingProfileName.of(name), defaultTemperature, intervals)
