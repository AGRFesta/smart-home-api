package org.agrfesta.sh.api.core.application.readmodels.areas

import org.agrfesta.sh.api.core.domain.areas.TemperatureInterval
import org.agrfesta.sh.api.core.domain.commons.Temperature
import java.time.DayOfWeek
import java.time.LocalTime

data class HeatingScheduleView(
    val defaultTemperature: Temperature,
    val intervals: List<IntervalView>
) {
    companion object {
        /**
         * Builds the view from domain intervals, sorting them by their first day of the week and then by
         * [TemperatureInterval.startTime], each with its days in week order — the ordering contract of
         * `GET /areas/{areaId}/heating-schedule` and of the heating profiles.
         *
         * This factory is the single point applying that contract: build the view through it,
         * not via the primary constructor, whenever intervals come from an unordered source.
         */
        fun from(
            defaultTemperature: Temperature,
            intervals: Collection<TemperatureInterval>
        ) = HeatingScheduleView(
            defaultTemperature = defaultTemperature,
            intervals = intervals.sortedWith(compareBy({ it.days.min() }, { it.startTime })).map {
                IntervalView(
                    temperature = it.temperature,
                    startTime = it.startTime,
                    endTime = it.endTime,
                    days = it.days.sorted()
                )
            }
        )
    }
}

data class IntervalView(
    val temperature: Temperature,
    val startTime: LocalTime,
    val endTime: LocalTime,
    val days: List<DayOfWeek>
)
