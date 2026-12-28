package org.agrfesta.sh.api.core.domain.areas

import org.agrfesta.sh.api.core.domain.commons.Temperature
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoField
import java.util.*

private const val MINUTES_IN_A_DAY = 24 * 60
private const val MINUTES_IN_A_WEEK = 7 * MINUTES_IN_A_DAY

/** The temperatures a heating schedule accepts, both ends included (see `docs/domain/HEATING_SCHEDULE.md`). */
val SCHEDULE_TEMPERATURE_RANGE: ClosedRange<Temperature> = Temperature.of("5")..Temperature.of("30")

/** States that [temperature] is outside [SCHEDULE_TEMPERATURE_RANGE], with the value and the two limits. */
fun scheduleTemperatureOutOfRangeMessage(temperature: Temperature): String {
    val min = SCHEDULE_TEMPERATURE_RANGE.start.value.toPlainString()
    val max = SCHEDULE_TEMPERATURE_RANGE.endInclusive.value.toPlainString()
    return "Invalid schedule temperature ${temperature.value.toPlainString()}, expected from $min to $max °C"
}

/** Throws an [IllegalArgumentException] when [temperature] is outside [SCHEDULE_TEMPERATURE_RANGE]. */
internal fun requireScheduleTemperature(temperature: Temperature) =
    require(temperature in SCHEDULE_TEMPERATURE_RANGE) { scheduleTemperatureOutOfRangeMessage(temperature) }

/**
 * Tells whether two of these intervals are active at the same moment of the week.
 */
fun Collection<TemperatureInterval>.hasOverlap(): Boolean {
    val segments = flatMap { it.weekSegments() }.sortedBy { it.start }
    return segments.zipWithNext().any { (previous, next) -> next.start < previous.end }
}

/** A span of minutes of the week, counted from Monday 00:00: [start] included, [end] excluded. */
private data class WeekSegment(val start: Int, val end: Int)

/**
 * The spans of the week during which this interval is active: one per day, split in two when the
 * Sunday span continues into Monday.
 */
private fun TemperatureInterval.weekSegments(): List<WeekSegment> {
    val startMinute = startTime.get(ChronoField.MINUTE_OF_DAY)
    val endMinute = endTime.get(ChronoField.MINUTE_OF_DAY)
    val duration = if (endTime < startTime) MINUTES_IN_A_DAY - startMinute + endMinute else endMinute - startMinute
    return days.flatMap { day ->
        val start = day.ordinal * MINUTES_IN_A_DAY + startMinute
        val end = start + duration
        if (end > MINUTES_IN_A_WEEK) {
            listOf(WeekSegment(start, MINUTES_IN_A_WEEK), WeekSegment(0, end - MINUTES_IN_A_WEEK))
        } else {
            listOf(WeekSegment(start, end))
        }
    }
}

/**
 * Represents the temperature settings for a specific area.
 *
 * @property areaId The unique identifier of the area.
 * @property defaultTemperature The default temperature to maintain when no schedule is active, within
 *   [SCHEDULE_TEMPERATURE_RANGE].
 * @property temperatureSchedule A set of scheduled temperature intervals.
 */
data class AreaTemperatureSetting(
    val areaId: UUID,
    val defaultTemperature: Temperature,
    val temperatureSchedule: Set<TemperatureInterval>
) {
    init {
        requireScheduleTemperature(defaultTemperature)
    }

    /** The temperature of the interval active at [time] of [day], or [defaultTemperature] when none is. */
    fun targetTemperatureAt(day: DayOfWeek, time: LocalTime): Temperature =
        temperatureSchedule.firstNotNullOfOrNull { it.temperatureAt(day, time) }
            ?: defaultTemperature
}

/**
 * Defines a time interval during which a specific temperature should be maintained.
 *
 * @property temperature The target temperature for this interval, within [SCHEDULE_TEMPERATURE_RANGE].
 * @property startTime The start time of the interval (inclusive).
 * @property endTime The end time of the interval (exclusive), different from [startTime]; when it precedes
 *   [startTime] the interval continues into the next morning.
 * @property days The days of the week on which the interval starts; at least one
 *   (see `docs/domain/HEATING_SCHEDULE.md`).
 */
data class TemperatureInterval(
    val temperature: Temperature,
    val startTime: LocalTime,
    val endTime: LocalTime,
    val days: Set<DayOfWeek>
) {
    init {
        require(days.isNotEmpty()) { "An interval must declare at least one day" }
        require(startTime != endTime) { "An interval starts and ends at the same time." }
        requireScheduleTemperature(temperature)
    }

    companion object {
        const val INTERVAL_TIME_FORMAT = "HH:mm"
        private val formatter = DateTimeFormatter.ofPattern(INTERVAL_TIME_FORMAT)
    }

    /**
     * The [temperature] when this interval is active at [time] of [day], null otherwise. The interval
     * belongs to the day it starts on: when [endTime] precedes [startTime] it continues into the next
     * morning, and an [endTime] of 00:00 ends it at midnight.
     */
    fun temperatureAt(day: DayOfWeek, time: LocalTime): Temperature? {
        val crossesMidnight = endTime < startTime
        val holdsOnItsDay = day in days && if (crossesMidnight) time >= startTime else time in startTime..<endTime
        val spillsFromDayBefore = crossesMidnight && day.minus(1) in days && time < endTime
        return if (holdsOnItsDay || spillsFromDayBefore) temperature else null
    }

    override fun toString() = "[${startTime.format(formatter)} <-> ${endTime.format(formatter)}]"
}
