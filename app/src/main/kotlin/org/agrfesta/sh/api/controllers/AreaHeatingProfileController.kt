package org.agrfesta.sh.api.controllers

import org.agrfesta.sh.api.core.application.ports.inbounds.heating.AssignHeatingProfileToAreaUseCase
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.GetAreaHeatingProfileUseCase
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.RemoveHeatingProfileFromAreaUseCase
import org.agrfesta.sh.api.core.domain.failures.AreaHeatingProfileRetrievalStorageFailure
import org.agrfesta.sh.api.core.domain.failures.AreaNotFound
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileNotFound
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileRemovalStorageFailure
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileRepositoryError
import org.springframework.http.HttpStatus.BAD_REQUEST
import org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR
import org.springframework.http.HttpStatus.NOT_FOUND
import org.springframework.http.HttpStatus.NO_CONTENT
import org.springframework.http.HttpStatus.OK
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.http.ResponseEntity.status
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import tools.jackson.databind.ObjectMapper
import java.util.UUID

@RestController
@RequestMapping("/areas/{areaId}/heating-profile")
class AreaHeatingProfileController(
    private val assignHeatingProfileToAreaUseCase: AssignHeatingProfileToAreaUseCase,
    private val getAreaHeatingProfileUseCase: GetAreaHeatingProfileUseCase,
    private val removeHeatingProfileFromAreaUseCase: RemoveHeatingProfileFromAreaUseCase,
    private val objectMapper: ObjectMapper
) {

    @GetMapping
    fun getHeatingProfile(@PathVariable areaId: UUID): ResponseEntity<Any> =
        getAreaHeatingProfileUseCase.execute(areaId).fold(
            { failure ->
                when (failure) {
                    is AreaNotFound -> areaNotFound(areaId)
                    AreaHeatingProfileRetrievalStorageFailure ->
                        internalServerError("Internal server error while retrieving the heating profile of the area.")
                }
            },
            { profileId -> status(OK).body(AreaHeatingProfileResponse(profileId)) }
        )

    @PutMapping(consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun assignHeatingProfile(
        @PathVariable areaId: UUID,
        @RequestBody(required = false) body: String?
    ): ResponseEntity<Any> {
        val profileId = body?.let { parseProfileId(it) }
            ?: return status(BAD_REQUEST).body(
                MessageResponse("The body must be a JSON object with a 'profileId' field: the id of a heating profile")
            )
        return assignHeatingProfileToAreaUseCase.execute(areaId, profileId).fold(
            { failure ->
                when (failure) {
                    is AreaNotFound -> areaNotFound(areaId)
                    is HeatingProfileNotFound -> status(NOT_FOUND)
                        .body(MessageResponse("Heating profile with id '$profileId' is missing!"))
                    HeatingProfileRepositoryError ->
                        internalServerError("Internal server error while assigning the heating profile to the area.")
                }
            },
            { status(NO_CONTENT).build() }
        )
    }

    @DeleteMapping
    fun removeHeatingProfile(@PathVariable areaId: UUID): ResponseEntity<Any> =
        removeHeatingProfileFromAreaUseCase.execute(areaId).fold(
            { failure ->
                when (failure) {
                    is AreaNotFound -> areaNotFound(areaId)
                    HeatingProfileRemovalStorageFailure ->
                        internalServerError("Internal server error while removing the heating profile of the area.")
                }
            },
            { status(NO_CONTENT).build() }
        )

    private fun areaNotFound(areaId: UUID): ResponseEntity<Any> =
        status(NOT_FOUND).body(MessageResponse("Area with id '$areaId' is missing!"))

    private fun internalServerError(message: String): ResponseEntity<Any> =
        status(INTERNAL_SERVER_ERROR).body(MessageResponse(message))

    private fun parseProfileId(body: String): UUID? =
        objectMapper.readJsonObject(body)?.get("profileId")?.takeIf { it.isString }?.stringValue()
            ?.let {
                try {
                    UUID.fromString(it)
                } catch (_: IllegalArgumentException) {
                    null
                }
            }
}

/** @property profileId the id of the profile the area follows, or `null` when it follows none. */
data class AreaHeatingProfileResponse(val profileId: UUID?)
