package org.agrfesta.sh.api.controllers

import jakarta.servlet.http.HttpServletRequest
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.CreateHeatingProfileUseCase
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.DeleteHeatingProfileUseCase
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.GetHeatingProfilesUseCase
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.UpdateHeatingProfileUseCase
import org.agrfesta.sh.api.core.application.readmodels.heating.HeatingProfileView
import org.agrfesta.sh.api.core.domain.areas.TemperatureInterval
import org.agrfesta.sh.api.core.domain.areas.scheduleTemperatureOutOfRangeMessage
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileCreationFailure
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileDeletionStorageFailure
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileFollowedByAreas
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileNameConflict
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileNotFound
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileRepositoryError
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileRetrievalStorageFailure
import org.agrfesta.sh.api.core.domain.failures.OverlappingIntervals
import org.agrfesta.sh.api.core.domain.failures.ScheduleTemperatureOutOfRange
import org.agrfesta.sh.api.core.domain.heating.HeatingProfileName
import org.springframework.http.HttpStatus.BAD_REQUEST
import org.springframework.http.HttpStatus.CONFLICT
import org.springframework.http.HttpStatus.CREATED
import org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR
import org.springframework.http.HttpStatus.NOT_FOUND
import org.springframework.http.HttpStatus.NO_CONTENT
import org.springframework.http.HttpStatus.OK
import org.springframework.http.HttpStatus.UNPROCESSABLE_CONTENT
import org.springframework.http.ResponseEntity
import org.springframework.http.ResponseEntity.status
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.math.BigDecimal
import java.util.UUID

@RestController
@RequestMapping("/heating/profiles")
class HeatingProfilesController(
    private val createHeatingProfileUseCase: CreateHeatingProfileUseCase,
    private val updateHeatingProfileUseCase: UpdateHeatingProfileUseCase,
    private val deleteHeatingProfileUseCase: DeleteHeatingProfileUseCase,
    private val getHeatingProfilesUseCase: GetHeatingProfilesUseCase
) {

    @PostMapping
    fun createHeatingProfile(
        @RequestBody request: HeatingProfileRequest,
        httpRequest: HttpServletRequest
    ): ResponseEntity<Any> = withNameAndIntervalsOf(request) { name, intervals ->
        createHeatingProfileUseCase.execute(
            name = name,
            defaultTemperature = Temperature.of(request.defaultTemperature),
            intervals = intervals
        ).fold(
            { failure -> failure.toResponse(name, httpRequest) },
            { profile -> status(CREATED).body(profile.toResponse()) }
        )
    }

    @PutMapping("/{profileId}")
    fun updateHeatingProfile(
        @PathVariable profileId: UUID,
        @RequestBody request: HeatingProfileRequest,
        httpRequest: HttpServletRequest
    ): ResponseEntity<Any> = withNameAndIntervalsOf(request) { name, intervals ->
        updateHeatingProfileUseCase.execute(
            profileId = profileId,
            name = name,
            defaultTemperature = Temperature.of(request.defaultTemperature),
            intervals = intervals
        ).fold(
            { failure ->
                when (failure) {
                    is HeatingProfileNotFound -> profileNotFound(profileId)
                    is HeatingProfileCreationFailure -> failure.toResponse(name, httpRequest)
                }
            },
            { profile -> status(OK).body(profile.toResponse()) }
        )
    }

    @DeleteMapping("/{profileId}")
    fun deleteHeatingProfile(@PathVariable profileId: UUID): ResponseEntity<Any> =
        deleteHeatingProfileUseCase.execute(profileId).fold(
            { failure ->
                when (failure) {
                    is HeatingProfileNotFound -> profileNotFound(profileId)
                    is HeatingProfileFollowedByAreas -> status(CONFLICT)
                        .body(MessageResponse(profileInUseMessage(profileId, failure.areaNames)))
                    HeatingProfileDeletionStorageFailure -> status(INTERNAL_SERVER_ERROR)
                        .body(MessageResponse("Internal server error while deleting the heating profile."))
                }
            },
            { status(NO_CONTENT).build() }
        )

    @GetMapping
    fun getHeatingProfiles(): ResponseEntity<Any> =
        getHeatingProfilesUseCase.execute().fold(
            { failure ->
                when (failure) {
                    HeatingProfileRetrievalStorageFailure -> status(INTERNAL_SERVER_ERROR)
                        .body(MessageResponse("Internal server error while retrieving the heating profiles."))
                }
            },
            { profiles -> status(OK).body(profiles.map { it.toResponse() }) }
        )

    /** Returns a `400` without calling [action] when the name or an interval of [request] is not valid. */
    private fun withNameAndIntervalsOf(
        request: HeatingProfileRequest,
        action: (HeatingProfileName, List<TemperatureInterval>) -> ResponseEntity<Any>
    ): ResponseEntity<Any> {
        val (name, intervals) = try {
            HeatingProfileName.of(request.name.orEmpty()) to request.intervals.map { it.toDomain() }
        } catch (e: IllegalArgumentException) {
            return status(BAD_REQUEST).body(MessageResponse(e.message ?: "Invalid request body"))
        }
        return action(name, intervals)
    }

    private fun profileNotFound(profileId: UUID): ResponseEntity<Any> =
        status(NOT_FOUND).body(MessageResponse("Heating profile with id '$profileId' is missing!"))

    private fun profileInUseMessage(profileId: UUID, areaNames: List<String>): String =
        if (areaNames.isEmpty()) {
            "Heating profile with id '$profileId' was in use during the request, try again"
        } else {
            "Heating profile with id '$profileId' is in use by the areas: ${areaNames.joinToString()}"
        }

    private fun HeatingProfileCreationFailure.toResponse(
        name: HeatingProfileName,
        httpRequest: HttpServletRequest
    ): ResponseEntity<Any> = when (this) {
        is ScheduleTemperatureOutOfRange -> status(BAD_REQUEST)
            .body(MessageResponse(scheduleTemperatureOutOfRangeMessage(temperature)))
        OverlappingIntervals -> status(UNPROCESSABLE_CONTENT)
            .body(overlappingIntervalsProblem(httpRequest.requestURI))
        HeatingProfileNameConflict -> status(CONFLICT)
            .body(MessageResponse("A heating profile '${name.value}' already exists!"))
        HeatingProfileRepositoryError -> status(INTERNAL_SERVER_ERROR)
            .body(MessageResponse("Internal server error while saving the heating profile."))
    }
}

data class HeatingProfileRequest(
    val name: String?,
    val defaultTemperature: BigDecimal,
    val intervals: List<IntervalRequest>
)

data class HeatingProfileResponse(
    val id: UUID,
    val name: String,
    val defaultTemperature: BigDecimal,
    val intervals: List<IntervalResponse>
)

fun HeatingProfileView.toResponse(): HeatingProfileResponse {
    val scheduleResponse = schedule.toResponse()
    return HeatingProfileResponse(
        id = uuid,
        name = name.value,
        defaultTemperature = scheduleResponse.defaultTemperature,
        intervals = scheduleResponse.intervals
    )
}
