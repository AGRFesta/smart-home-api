package org.agrfesta.sh.api.controllers

import org.agrfesta.sh.api.core.domain.areas.TemperatureInterval
import org.agrfesta.sh.api.core.domain.areas.TemperatureInterval.Companion.INTERVAL_TIME_FORMAT
import org.agrfesta.sh.api.core.domain.commons.Temperature
import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

private val timeFormatter = DateTimeFormatter.ofPattern(INTERVAL_TIME_FORMAT)

data class HeatingScheduleRequest(
    val defaultTemperature: BigDecimal,
    val intervals: List<IntervalRequest>
)

data class IntervalRequest(
    val temperature: BigDecimal,
    val startTime: String,
    val endTime: String,
    val days: List<String?>? = null
) {
    /**
     * Builds the domain interval.
     *
     * @throws IllegalArgumentException when a value has the wrong format or violates a rule of the domain.
     */
    fun toDomain() = TemperatureInterval(
        temperature = Temperature.of(temperature),
        startTime = parseTime(startTime),
        endTime = parseTime(endTime),
        days = days.orEmpty().map(::parseDay).toSet()
    )
}

private fun parseTime(value: String): LocalTime =
    try {
        LocalTime.parse(value, timeFormatter)
    } catch (e: DateTimeParseException) {
        throw IllegalArgumentException("Invalid time format '$value', expected $INTERVAL_TIME_FORMAT")
    }

private fun parseDay(value: String?): DayOfWeek =
    try {
        DayOfWeek.valueOf(requireNotNull(value).trim().uppercase())
    } catch (e: IllegalArgumentException) {
        throw IllegalArgumentException("Invalid day '$value', expected one of ${DayOfWeek.entries}", e)
    }
