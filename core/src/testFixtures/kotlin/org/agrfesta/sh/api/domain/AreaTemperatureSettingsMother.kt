package org.agrfesta.sh.api.domain

import java.time.DayOfWeek
import java.time.LocalTime
import java.util.*
import org.agrfesta.sh.api.core.domain.areas.AreaTemperatureSetting
import org.agrfesta.sh.api.core.domain.areas.TemperatureInterval
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.test.mothers.aDailyTime
import org.agrfesta.test.mothers.aRandomTemperature

/**
 * A time left out is generated different from the other one, so the interval is always valid; two equal
 * times passed explicitly still build an invalid interval.
 */
fun aTemperatureInterval(
    temperature: Temperature = aRandomTemperature(),
    startTime: LocalTime? = null,
    endTime: LocalTime? = null,
    days: Set<DayOfWeek> = DayOfWeek.entries.toSet()
): TemperatureInterval {
    val start = startTime ?: aDailyTime().differentFrom(endTime)
    val end = endTime ?: aDailyTime().differentFrom(start)
    return TemperatureInterval(temperature, start, end, days)
}

private fun LocalTime.differentFrom(other: LocalTime?): LocalTime = if (this == other) plusMinutes(1) else this

fun anAreaTemperatureSetting(
    areaId: UUID = UUID.randomUUID(),
    defaultTemperature: Temperature = aRandomTemperature(),
    temperatureSchedule: Set<TemperatureInterval> = emptySet()
) = AreaTemperatureSetting(areaId, defaultTemperature, temperatureSchedule)
