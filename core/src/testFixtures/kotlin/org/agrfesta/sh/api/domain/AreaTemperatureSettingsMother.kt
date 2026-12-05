package org.agrfesta.sh.api.domain

import java.time.DayOfWeek
import java.time.LocalTime
import java.util.*
import org.agrfesta.sh.api.core.domain.areas.AreaTemperatureSetting
import org.agrfesta.sh.api.core.domain.areas.TemperatureInterval
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.test.mothers.aDailyTime
import org.agrfesta.test.mothers.aRandomTemperature

fun aTemperatureInterval(
    temperature: Temperature = aRandomTemperature(),
    startTime: LocalTime = aDailyTime(),
    endTime: LocalTime = aDailyTime(),
    days: Set<DayOfWeek> = DayOfWeek.entries.toSet()
) = TemperatureInterval(temperature, startTime, endTime, days)

fun anAreaTemperatureSetting(
    areaId: UUID = UUID.randomUUID(),
    defaultTemperature: Temperature = aRandomTemperature(),
    temperatureSchedule: Set<TemperatureInterval> = emptySet()
) = AreaTemperatureSetting(areaId, defaultTemperature, temperatureSchedule)
