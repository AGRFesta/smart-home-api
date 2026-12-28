package org.agrfesta.sh.api.controllers

import arrow.core.left
import arrow.core.right
import com.ninjasquad.springmockk.MockkBean
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.mockk.every
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.AssignHeatingProfileToAreaUseCase
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.GetAreaHeatingProfileUseCase
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.RemoveHeatingProfileFromAreaUseCase
import org.agrfesta.sh.api.core.domain.failures.AreaHeatingProfileRetrievalStorageFailure
import org.agrfesta.sh.api.core.domain.failures.AreaNotFound
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileNotFound
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileRemovalStorageFailure
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileRepositoryError
import org.agrfesta.sh.api.core.serialization.JacksonConfiguration
import org.agrfesta.sh.api.security.SecurityConfig
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Import
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.TestConstructor
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.ObjectMapper
import java.util.UUID

@WebMvcTest(AreaHeatingProfileController::class)
@Import(SecurityConfig::class, JacksonConfiguration::class)
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
@ActiveProfiles("test")
class AreaHeatingProfileControllerMvcSliceTest(
    private val mockMvc: MockMvc,
    private val objectMapper: ObjectMapper,
    @MockkBean private val assignHeatingProfileToAreaUseCase: AssignHeatingProfileToAreaUseCase,
    @MockkBean private val getAreaHeatingProfileUseCase: GetAreaHeatingProfileUseCase,
    @MockkBean private val removeHeatingProfileFromAreaUseCase: RemoveHeatingProfileFromAreaUseCase
) {
    private val authTestSupport = AuthTestSupport(mockMvc, objectMapper)
    private val areaId = UUID.randomUUID()
    private val profileId = UUID.randomUUID()
    private val path = "/areas/$areaId/heating-profile"

    // /// assignHeatingProfile ////////////////////////////////////////////////////////////////////////////////////////

    @TestFactory fun `assignHeatingProfile() auth tests`() = authTestSupport.dynamicTestsBy {
        put(path).contentType("application/json").content("""{"profileId": "$profileId"}""")
    }

    @Test fun `assignHeatingProfile() returns 204 with no body on success`() {
        // Given
        every { assignHeatingProfileToAreaUseCase.execute(areaId, profileId) } returns Unit.right()

        // When
        val response = mockMvc.perform(
            put(path).contentType("application/json").authenticated().content("""{"profileId": "$profileId"}""")
        )

        // Then
        response.andExpect(status().isNoContent).andReturn().response.contentAsString shouldBe ""
    }

    @TestFactory fun `assignHeatingProfile() returns 400 when profileId is missing or not valid`() =
        listOf(
            "profileId is missing" to "{}",
            "profileId is null" to """{"profileId": null}""",
            "profileId is not a UUID" to """{"profileId": "Antigelo"}""",
            "profileId is not a string" to """{"profileId": 42}""",
            "there is no body" to null,
            "the body is not JSON" to "profileId=$profileId"
        ).map { (case, body) ->
            DynamicTest.dynamicTest("when $case") {
                // Given
                val request = put(path).contentType("application/json").authenticated()
                body?.let { request.content(it) }

                // When
                val response = mockMvc.perform(request)

                // Then
                response.andExpect(status().isBadRequest).message() shouldBe
                    "The body must be a JSON object with a 'profileId' field: the id of a heating profile"
            }
        }

    @Test fun `assignHeatingProfile() returns 404 when the area is not found`() {
        // Given
        every { assignHeatingProfileToAreaUseCase.execute(areaId, profileId) } returns AreaNotFound(areaId).left()

        // When
        val response = mockMvc.perform(
            put(path).contentType("application/json").authenticated().content("""{"profileId": "$profileId"}""")
        )

        // Then
        response.andExpect(status().isNotFound).message() shouldBe "Area with id '$areaId' is missing!"
    }

    @Test fun `assignHeatingProfile() returns 404 when the profile is not found`() {
        // Given
        every { assignHeatingProfileToAreaUseCase.execute(areaId, profileId) } returns
            HeatingProfileNotFound(profileId).left()

        // When
        val response = mockMvc.perform(
            put(path).contentType("application/json").authenticated().content("""{"profileId": "$profileId"}""")
        )

        // Then
        response.andExpect(status().isNotFound).message() shouldBe
            "Heating profile with id '$profileId' is missing!"
    }

    @Test fun `assignHeatingProfile() returns 500 when persistence fails`() {
        // Given
        every { assignHeatingProfileToAreaUseCase.execute(areaId, profileId) } returns
            HeatingProfileRepositoryError.left()

        // When
        val response = mockMvc.perform(
            put(path).contentType("application/json").authenticated().content("""{"profileId": "$profileId"}""")
        )

        // Then
        response.andExpect(status().isInternalServerError).message() shouldBe
            "Internal server error while assigning the heating profile to the area."
    }

    // /// getHeatingProfile ///////////////////////////////////////////////////////////////////////////////////////////

    @TestFactory fun `getHeatingProfile() auth tests`() = authTestSupport.dynamicTestsBy { get(path) }

    @Test fun `getHeatingProfile() returns 200 with the id of the followed profile`() {
        // Given
        every { getAreaHeatingProfileUseCase.execute(areaId) } returns profileId.right()

        // When
        val response = mockMvc.perform(get(path).authenticated())

        // Then
        response.andExpect(status().isOk).andReturn().response.contentAsString shouldBe
            """{"profileId":"$profileId"}"""
    }

    @Test fun `getHeatingProfile() returns 200 with a null profileId when the area follows no profile`() {
        // Given
        every { getAreaHeatingProfileUseCase.execute(areaId) } returns null.right()

        // When
        val response = mockMvc.perform(get(path).authenticated())

        // Then
        withClue("the field should be present in the body, with a null value") {
            response.andExpect(status().isOk).andReturn().response.contentAsString shouldBe """{"profileId":null}"""
        }
    }

    @Test fun `getHeatingProfile() returns 404 when the area is not found`() {
        // Given
        every { getAreaHeatingProfileUseCase.execute(areaId) } returns AreaNotFound(areaId).left()

        // When
        val response = mockMvc.perform(get(path).authenticated())

        // Then
        response.andExpect(status().isNotFound).message() shouldBe "Area with id '$areaId' is missing!"
    }

    @Test fun `getHeatingProfile() returns 500 when persistence fails`() {
        // Given
        every { getAreaHeatingProfileUseCase.execute(areaId) } returns
            AreaHeatingProfileRetrievalStorageFailure.left()

        // When
        val response = mockMvc.perform(get(path).authenticated())

        // Then
        response.andExpect(status().isInternalServerError).message() shouldBe
            "Internal server error while retrieving the heating profile of the area."
    }

    // /// removeHeatingProfile ////////////////////////////////////////////////////////////////////////////////////////

    @TestFactory fun `removeHeatingProfile() auth tests`() = authTestSupport.dynamicTestsBy { delete(path) }

    @Test fun `removeHeatingProfile() returns 204 with no body on success`() {
        // Given
        every { removeHeatingProfileFromAreaUseCase.execute(areaId) } returns Unit.right()

        // When
        val response = mockMvc.perform(delete(path).authenticated())

        // Then
        response.andExpect(status().isNoContent).andReturn().response.contentAsString shouldBe ""
    }

    @Test fun `removeHeatingProfile() returns 404 when the area is not found`() {
        // Given
        every { removeHeatingProfileFromAreaUseCase.execute(areaId) } returns AreaNotFound(areaId).left()

        // When
        val response = mockMvc.perform(delete(path).authenticated())

        // Then
        response.andExpect(status().isNotFound).message() shouldBe "Area with id '$areaId' is missing!"
    }

    @Test fun `removeHeatingProfile() returns 500 when persistence fails`() {
        // Given
        every { removeHeatingProfileFromAreaUseCase.execute(areaId) } returns
            HeatingProfileRemovalStorageFailure.left()

        // When
        val response = mockMvc.perform(delete(path).authenticated())

        // Then
        response.andExpect(status().isInternalServerError).message() shouldBe
            "Internal server error while removing the heating profile of the area."
    }

    // /////////////////////////////////////////////////////////////////////////////////////////////////////////////////

    /** The message of a [MessageResponse] body. */
    private fun ResultActions.message(): String =
        objectMapper.readValue(andReturn().response.contentAsString, MessageResponse::class.java).message
}
