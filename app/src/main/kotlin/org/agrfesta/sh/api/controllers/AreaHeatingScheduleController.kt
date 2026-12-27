package org.agrfesta.sh.api.controllers

import jakarta.servlet.http.HttpServletRequest
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.DeleteHeatingScheduleUseCase
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.GetHeatingScheduleUseCase
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.ReplaceHeatingScheduleUseCase
import org.agrfesta.sh.api.core.domain.areas.TemperatureInterval
import org.agrfesta.sh.api.core.domain.areas.TemperatureInterval.Companion.INTERVAL_TIME_FORMAT
import org.agrfesta.sh.api.core.domain.areas.scheduleTemperatureOutOfRangeMessage
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.failures.AreaNotFound
import org.agrfesta.sh.api.core.domain.failures.HeatingScheduleDeletionStorageFailure
import org.agrfesta.sh.api.core.domain.failures.HeatingScheduleRepositoryError
import org.agrfesta.sh.api.core.domain.failures.HeatingScheduleRetrievalStorageFailure
import org.agrfesta.sh.api.core.domain.failures.OverlappingIntervals
import org.agrfesta.sh.api.core.domain.failures.ScheduleTemperatureOutOfRange
import org.springframework.http.HttpStatus.BAD_REQUEST
import org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR
import org.springframework.http.HttpStatus.NOT_FOUND
import org.springframework.http.HttpStatus.NO_CONTENT
import org.springframework.http.HttpStatus.OK
import org.springframework.http.HttpStatus.UNPROCESSABLE_CONTENT
import org.springframework.http.ProblemDetail
import org.springframework.http.ResponseEntity
import org.springframework.http.ResponseEntity.status
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.math.BigDecimal
import java.net.URI
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.UUID

private val timeFormatter = DateTimeFormatter.ofPattern(INTERVAL_TIME_FORMAT)

@RestController
@RequestMapping("/areas")
class AreaHeatingScheduleController(
    private val deleteHeatingScheduleUseCase: DeleteHeatingScheduleUseCase,
    private val replaceHeatingScheduleUseCase: ReplaceHeatingScheduleUseCase,
    private val getHeatingScheduleUseCase: GetHeatingScheduleUseCase
) {
    companion object {
        val DEFAULT_TEMPERATURE: BigDecimal = Temperature.of("20.0").value
    }

    @GetMapping("/{areaId}/heating-schedule")
    fun getHeatingSchedule(@PathVariable areaId: UUID): ResponseEntity<Any> =
        getHeatingScheduleUseCase.execute(areaId).fold(
            { failure ->
                when (failure) {
                    is AreaNotFound -> status(NOT_FOUND)
                        .body(MessageResponse("Area with id '$areaId' is missing!"))
                    HeatingScheduleRetrievalStorageFailure -> status(INTERNAL_SERVER_ERROR)
                        .body(MessageResponse("Internal server error while retrieving heating schedule."))
                }
            },
            { schedule ->
                val response = schedule?.toResponse() ?: HeatingScheduleResponse(
                    defaultTemperature = DEFAULT_TEMPERATURE,
                    intervals = emptyList()
                )
                status(OK).body(response)
            }
        )

    @DeleteMapping("/{areaId}/heating-schedule")
    fun deleteHeatingSchedule(@PathVariable areaId: UUID): ResponseEntity<Any> =
        deleteHeatingScheduleUseCase.execute(areaId).fold(
            { failure ->
                when (failure) {
                    is AreaNotFound -> status(NOT_FOUND)
                        .body(MessageResponse("Area with id '$areaId' is missing!"))
                    HeatingScheduleDeletionStorageFailure -> status(INTERNAL_SERVER_ERROR)
                        .body(MessageResponse("Internal server error while deleting heating schedule."))
                }
            },
            { status(NO_CONTENT).build() }
        )

    @PutMapping("/{areaId}/heating-schedule")
    fun replaceHeatingSchedule(
        @PathVariable areaId: UUID,
        @RequestBody request: HeatingScheduleRequest,
        httpRequest: HttpServletRequest
    ): ResponseEntity<Any> {
        val (intervals, defaultTemperature) = try {
            val domainIntervals = request.intervals.map {
                TemperatureInterval(
                    temperature = Temperature.of(it.temperature),
                    startTime = parseTime(it.startTime),
                    endTime = parseTime(it.endTime),
                    days = it.days.orEmpty().map(::parseDay).toSet()
                )
            }
            domainIntervals to Temperature.of(request.defaultTemperature)
        } catch (e: IllegalArgumentException) {
            return status(BAD_REQUEST).body(MessageResponse(e.message ?: "Invalid request body"))
        }
        return replaceHeatingScheduleUseCase.execute(
            areaId = areaId,
            defaultTemperature = defaultTemperature,
            intervals = intervals
        ).fold(
            { failure ->
                when (failure) {
                    is ScheduleTemperatureOutOfRange -> status(BAD_REQUEST)
                        .body(MessageResponse(scheduleTemperatureOutOfRangeMessage(failure.temperature)))
                    OverlappingIntervals -> {
                        val problem = ProblemDetail.forStatusAndDetail(
                            UNPROCESSABLE_CONTENT,
                            "The provided heating intervals overlap."
                        )
                        problem.title = "Overlapping Intervals"
                        // Spring Framework 7 leaves type and instance null unless the code sets them.
                        problem.type = URI.create("about:blank")
                        problem.instance = URI.create(httpRequest.requestURI)
                        status(UNPROCESSABLE_CONTENT).body(problem)
                    }
                    is AreaNotFound -> status(NOT_FOUND)
                        .body(MessageResponse("Area with id '$areaId' is missing!"))
                    HeatingScheduleRepositoryError -> status(INTERNAL_SERVER_ERROR)
                        .body(MessageResponse("Internal server error while saving heating schedule."))
                }
            },
            { schedule -> status(OK).body(schedule.toResponse()) }
        )
    }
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

data class HeatingScheduleRequest(
    val defaultTemperature: BigDecimal,
    val intervals: List<IntervalRequest>
)

data class IntervalRequest(
    val temperature: BigDecimal,
    val startTime: String,
    val endTime: String,
    val days: List<String?>? = null
)
