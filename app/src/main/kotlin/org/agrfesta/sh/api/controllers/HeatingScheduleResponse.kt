package org.agrfesta.sh.api.controllers

import org.agrfesta.sh.api.core.application.readmodels.areas.HeatingScheduleView
import org.agrfesta.sh.api.core.domain.areas.TemperatureInterval.Companion.INTERVAL_TIME_FORMAT
import org.springframework.http.HttpStatus.UNPROCESSABLE_CONTENT
import org.springframework.http.ProblemDetail
import java.math.BigDecimal
import java.net.URI
import java.time.format.DateTimeFormatter

private val timeFormatter = DateTimeFormatter.ofPattern(INTERVAL_TIME_FORMAT)

data class HeatingScheduleResponse(
    val defaultTemperature: BigDecimal,
    val intervals: List<IntervalResponse>
)

data class IntervalResponse(
    val temperature: BigDecimal,
    val startTime: String,
    val endTime: String,
    val days: List<String>
)

/** The body of a 422 for a schedule whose intervals overlap; [requestUri] is the path of the request. */
fun overlappingIntervalsProblem(requestUri: String): ProblemDetail =
    ProblemDetail.forStatusAndDetail(UNPROCESSABLE_CONTENT, "The provided heating intervals overlap.").apply {
        title = "Overlapping Intervals"
        // Spring Framework 7 leaves type and instance null unless the code sets them.
        type = URI.create("about:blank")
        instance = URI.create(requestUri)
    }

fun HeatingScheduleView.toResponse() = HeatingScheduleResponse(
    defaultTemperature = defaultTemperature.value,
    intervals = intervals.map {
        IntervalResponse(
            temperature = it.temperature.value,
            startTime = it.startTime.format(timeFormatter),
            endTime = it.endTime.format(timeFormatter),
            days = it.days.map { day -> day.name }
        )
    }
)
