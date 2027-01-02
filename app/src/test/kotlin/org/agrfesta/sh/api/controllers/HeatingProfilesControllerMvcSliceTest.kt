package org.agrfesta.sh.api.controllers

import arrow.core.left
import arrow.core.right
import com.ninjasquad.springmockk.MockkBean
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.mockk.every
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.CreateHeatingProfileUseCase
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.DeleteHeatingProfileUseCase
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.GetHeatingProfilesUseCase
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.UpdateHeatingProfileUseCase
import org.agrfesta.sh.api.core.application.readmodels.heating.HeatingProfileView
import org.agrfesta.sh.api.core.domain.areas.TemperatureInterval
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileCreationFailure
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileDeletionStorageFailure
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileFollowedByAreas
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileNameConflict
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileNotFound
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileRepositoryError
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileRetrievalStorageFailure
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileUpdateFailure
import org.agrfesta.sh.api.core.domain.failures.OverlappingIntervals
import org.agrfesta.sh.api.core.domain.failures.ScheduleTemperatureOutOfRange
import org.agrfesta.sh.api.core.domain.heating.HeatingProfileName
import org.agrfesta.sh.api.core.serialization.JacksonConfiguration
import org.agrfesta.sh.api.domain.aHeatingProfile
import org.agrfesta.sh.api.security.SecurityConfig
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Import
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.TestConstructor
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultMatcher
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.ObjectMapper
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.LocalTime
import java.util.UUID

private const val ANTIGELO = """{"name": "Antigelo", "defaultTemperature": 7, "intervals": []}"""
private const val DAY_NAMES = "[MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY]"
private const val VALID_INTERVAL =
    """{"temperature": 21, "startTime": "07:00", "endTime": "09:00", "days": ["MONDAY"]}"""
private const val SAME_TIME_INTERVAL =
    """{"temperature": 21, "startTime": "07:00", "endTime": "07:00", "days": ["MONDAY"]}"""

@WebMvcTest(HeatingProfilesController::class)
@Import(SecurityConfig::class, JacksonConfiguration::class)
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
@ActiveProfiles("test")
class HeatingProfilesControllerMvcSliceTest(
    private val mockMvc: MockMvc,
    private val objectMapper: ObjectMapper,
    @MockkBean private val createHeatingProfileUseCase: CreateHeatingProfileUseCase,
    @MockkBean private val updateHeatingProfileUseCase: UpdateHeatingProfileUseCase,
    @MockkBean private val deleteHeatingProfileUseCase: DeleteHeatingProfileUseCase,
    @MockkBean private val getHeatingProfilesUseCase: GetHeatingProfilesUseCase
) {
    private val authTestSupport = AuthTestSupport(mockMvc, objectMapper)
    private val profileId = UUID.randomUUID()

    // /// createHeatingProfile /////////////////////////////////////////////////////////////////////////////////////////

    @TestFactory fun `createHeatingProfile() auth tests`() = authTestSupport.dynamicTestsBy {
        post("/heating/profiles")
            .contentType("application/json")
            .content(ANTIGELO)
    }

    @Test fun `createHeatingProfile() returns 201 with the created profile`() {
        // Given
        val interval = TemperatureInterval(
            temperature = Temperature.of("21"),
            startTime = LocalTime.of(8, 0),
            endTime = LocalTime.of(23, 0),
            days = setOf(SATURDAY)
        )
        val profile = aHeatingProfile(
            name = "Weekend",
            defaultTemperature = Temperature.of("19"),
            intervals = setOf(interval)
        )
        every {
            createHeatingProfileUseCase.execute(profile.name, profile.defaultTemperature, listOf(interval))
        } returns HeatingProfileView.from(profile).right()

        // When
        val responseBody = mockMvc.perform(
            post("/heating/profiles")
                .contentType("application/json")
                .authenticated()
                .content(
                    """
                    {"name": " Weekend ", "defaultTemperature": 19, "intervals": [
                        {"temperature": 21, "startTime": "08:00", "endTime": "23:00", "days": ["SATURDAY"]}
                    ]}
                    """.trimIndent()
                )
        )
            .andExpect(status().isCreated)
            .andReturn().response.contentAsString

        // Then
        withClue("the body should be the created profile, with its id and its schedule") {
            objectMapper.readTree(responseBody) shouldBe objectMapper.readTree(
                """
                {"id": "${profile.uuid}", "name": "Weekend", "defaultTemperature": 19, "intervals": [
                    {"temperature": 21, "startTime": "08:00", "endTime": "23:00", "days": ["SATURDAY"]}
                ]}
                """.trimIndent()
            )
        }
    }

    @TestFactory fun `createHeatingProfile() returns 400 when the name is missing or blank`() = listOf(
        "a missing name" to "",
        "an empty name" to """"name": "",""",
        "a name of spaces" to """"name": "   ",""",
    ).map { (case, nameField) ->
        dynamicTest("$case is rejected") {
            // When
            val response = createExpecting(
                status().isBadRequest,
                """{$nameField "defaultTemperature": 7, "intervals": []}"""
            )

            // Then
            withClue("the message should say that the name is blank") {
                response.message shouldBe "The name of a heating profile must not be blank"
            }
        }
    }

    @TestFactory fun `createHeatingProfile() returns 400 when the name breaks a rule on its characters`() = listOf(
        Triple(
            "a name of 101 characters",
            "a".repeat(101),
            "The name of a heating profile must not exceed 100 characters"
        ),
        Triple(
            "a name with a NUL character",
            "Anti\\u0000gelo",
            "The name of a heating profile must not contain control characters"
        ),
    ).map { (case, name, message) ->
        dynamicTest("$case is rejected") {
            // When
            val response = createExpecting(
                status().isBadRequest,
                """{"name": "$name", "defaultTemperature": 7, "intervals": []}"""
            )

            // Then
            withClue("the message should name the broken rule") { response.message shouldBe message }
        }
    }

    @Test fun `createHeatingProfile() returns 400 when the default temperature is out of range`() {
        // Given
        val outOfRange = Temperature.of("4.99")
        every {
            createHeatingProfileUseCase.execute(HeatingProfileName.of("Antigelo"), outOfRange, emptyList())
        } returns ScheduleTemperatureOutOfRange(outOfRange).left()

        // When
        val response = createExpecting(
            status().isBadRequest,
            """{"name": "Antigelo", "defaultTemperature": 4.99, "intervals": []}"""
        )

        // Then
        withClue("the message should contain the rejected value and the two limits") {
            response.message shouldBe "Invalid schedule temperature 4.99, expected from 5 to 30 °C"
        }
    }

    @TestFactory fun `createHeatingProfile() returns 400 when an interval is not valid`() = listOf(
        Triple(
            "a temperature out of range",
            """{"temperature": 30.01, "startTime": "07:00", "endTime": "09:00", "days": ["MONDAY"]}""",
            "Invalid schedule temperature 30.01, expected from 5 to 30 °C"
        ),
        Triple(
            "equal start and end times",
            """{"temperature": 21, "startTime": "07:00", "endTime": "07:00", "days": ["MONDAY"]}""",
            "An interval starts and ends at the same time."
        ),
        Triple(
            "no days",
            """{"temperature": 21, "startTime": "07:00", "endTime": "09:00"}""",
            "An interval must declare at least one day"
        ),
        Triple(
            "an empty list of days",
            """{"temperature": 21, "startTime": "07:00", "endTime": "09:00", "days": []}""",
            "An interval must declare at least one day"
        ),
        Triple(
            "a day that does not exist",
            """{"temperature": 21, "startTime": "07:00", "endTime": "09:00", "days": ["MONDAY", "FUNDAY"]}""",
            "Invalid day 'FUNDAY', expected one of $DAY_NAMES"
        ),
        Triple(
            "a null day",
            """{"temperature": 21, "startTime": "07:00", "endTime": "09:00", "days": [null]}""",
            "Invalid day 'null', expected one of $DAY_NAMES"
        ),
    ).map { (case, interval, message) ->
        dynamicTest("an interval with $case is rejected") {
            // When
            val response = createExpecting(
                status().isBadRequest,
                """{"name": "Lavoro", "defaultTemperature": 19, "intervals": [$interval]}"""
            )

            // Then
            withClue("the message should name the broken rule") { response.message shouldBe message }
        }
    }

    @TestFactory fun `createHeatingProfile() rejects equal start and end times before the overlap check`() = listOf(
        "follows" to "$VALID_INTERVAL, $SAME_TIME_INTERVAL",
        "precedes" to "$SAME_TIME_INTERVAL, $VALID_INTERVAL",
    ).map { (position, intervals) ->
        dynamicTest("an interval with equal times that $position a valid one is rejected") {
            // Given
            every { createHeatingProfileUseCase.execute(any(), any(), any()) } returns OverlappingIntervals.left()

            // When
            val response = createExpecting(
                status().isBadRequest,
                """{"name": "Lavoro", "defaultTemperature": 19, "intervals": [$intervals]}"""
            )

            // Then
            withClue("the message should name the equal times, not the overlap") {
                response.message shouldBe "An interval starts and ends at the same time."
            }
        }
    }

    @Test fun `createHeatingProfile() accepts the days whatever their case, repetitions and spaces`() {
        // Given
        val interval = TemperatureInterval(
            temperature = Temperature.of("21"),
            startTime = LocalTime.of(7, 0),
            endTime = LocalTime.of(9, 0),
            days = setOf(MONDAY, FRIDAY)
        )
        val profile = aHeatingProfile(
            name = "Lavoro",
            defaultTemperature = Temperature.of("19"),
            intervals = setOf(interval)
        )
        every {
            createHeatingProfileUseCase.execute(profile.name, profile.defaultTemperature, listOf(interval))
        } returns HeatingProfileView.from(profile).right()

        // When
        val response = mockMvc.perform(
            post("/heating/profiles")
                .contentType("application/json")
                .authenticated()
                .content(
                    """
                    {"name": "Lavoro", "defaultTemperature": 19, "intervals": [
                        {"temperature": 21, "startTime": "07:00", "endTime": "09:00",
                         "days": ["friday ", " Monday", "MONDAY"]}
                    ]}
                    """.trimIndent()
                )
        ).andReturn().response

        // Then
        withClue("the use case should receive monday and friday, once each, and create the profile") {
            response.status shouldBe 201
        }
    }

    @Test fun `createHeatingProfile() returns 422 with problem detail when intervals overlap`() {
        // Given
        givenCreationOfAntigeloFailsWith(OverlappingIntervals)

        // When
        val response = mockMvc.perform(
            post("/heating/profiles")
                .contentType("application/json")
                .authenticated()
                .content(ANTIGELO)
        )
            .andExpect(status().isUnprocessableContent)
            .andReturn().response

        // Then
        withClue("the 422 should be served as application/problem+json") {
            response.contentType shouldBe "application/problem+json"
        }
        withClue("the problem detail should explain the failure and name the path of the request") {
            objectMapper.readTree(response.contentAsString) shouldBe objectMapper.readTree(
                """
                {"type": "about:blank", "title": "Overlapping Intervals", "status": 422,
                 "detail": "The provided heating intervals overlap.", "instance": "/heating/profiles"}
                """.trimIndent()
            )
        }
    }

    @Test fun `createHeatingProfile() returns 409 when the name is in use`() {
        // Given
        givenCreationOfAntigeloFailsWith(HeatingProfileNameConflict)

        // When
        val response = createExpecting(status().isConflict, ANTIGELO)

        // Then
        withClue("the message should name the profile that already exists") {
            response.message shouldBe "A heating profile 'Antigelo' already exists!"
        }
    }

    @Test fun `createHeatingProfile() returns 500 when persistence fails`() {
        // Given
        givenCreationOfAntigeloFailsWith(HeatingProfileRepositoryError)

        // When
        val response = createExpecting(status().isInternalServerError, ANTIGELO)

        // Then
        withClue("the message should say that the save failed") {
            response.message shouldBe "Internal server error while saving the heating profile."
        }
    }

    // /// updateHeatingProfile /////////////////////////////////////////////////////////////////////////////////////////

    @TestFactory fun `updateHeatingProfile() auth tests`() = authTestSupport.dynamicTestsBy {
        put("/heating/profiles/$profileId")
            .contentType("application/json")
            .content(ANTIGELO)
    }

    @Test fun `updateHeatingProfile() returns 200 with the updated profile`() {
        // Given
        val interval = TemperatureInterval(
            temperature = Temperature.of("21"),
            startTime = LocalTime.of(8, 0),
            endTime = LocalTime.of(23, 0),
            days = setOf(SATURDAY)
        )
        val office = aHeatingProfile(
            name = "Ufficio",
            defaultTemperature = Temperature.of("19"),
            intervals = setOf(interval)
        )
        every {
            updateHeatingProfileUseCase.execute(office.uuid, office.name, office.defaultTemperature, listOf(interval))
        } returns HeatingProfileView.from(office).right()

        // When
        val responseBody = mockMvc.perform(
            put("/heating/profiles/${office.uuid}")
                .contentType("application/json")
                .authenticated()
                .content(
                    """
                    {"name": " Ufficio ", "defaultTemperature": 19, "intervals": [
                        {"temperature": 21, "startTime": "08:00", "endTime": "23:00", "days": ["SATURDAY"]}
                    ]}
                    """.trimIndent()
                )
        )
            .andExpect(status().isOk)
            .andReturn().response.contentAsString

        // Then
        withClue("the body should be the updated profile, with its id and its schedule") {
            objectMapper.readTree(responseBody) shouldBe objectMapper.readTree(
                """
                {"id": "${office.uuid}", "name": "Ufficio", "defaultTemperature": 19, "intervals": [
                    {"temperature": 21, "startTime": "08:00", "endTime": "23:00", "days": ["SATURDAY"]}
                ]}
                """.trimIndent()
            )
        }
    }

    @TestFactory fun `updateHeatingProfile() returns 400 when the name or an interval is not valid`() = listOf(
        Triple(
            "a blank name",
            """{"name": "   ", "defaultTemperature": 7, "intervals": []}""",
            "The name of a heating profile must not be blank"
        ),
        Triple(
            "an interval with equal start and end times",
            """
            {"name": "Lavoro", "defaultTemperature": 19, "intervals": [
                {"temperature": 21, "startTime": "07:00", "endTime": "07:00", "days": ["MONDAY"]}
            ]}
            """.trimIndent(),
            "An interval starts and ends at the same time."
        ),
    ).map { (case, body, message) ->
        dynamicTest("$case is rejected") {
            // When
            val response = updateExpecting(status().isBadRequest, body)

            // Then
            withClue("the message should name the broken rule") { response.message shouldBe message }
        }
    }

    @Test fun `updateHeatingProfile() returns 400 when the default temperature is out of range`() {
        // Given
        val outOfRange = Temperature.of("200")
        every {
            updateHeatingProfileUseCase.execute(profileId, HeatingProfileName.of("Lavoro"), outOfRange, emptyList())
        } returns ScheduleTemperatureOutOfRange(outOfRange).left()

        // When
        val response = updateExpecting(
            status().isBadRequest,
            """{"name": "Lavoro", "defaultTemperature": 200, "intervals": []}"""
        )

        // Then
        withClue("the message should contain the rejected value and the two limits") {
            response.message shouldBe "Invalid schedule temperature 200, expected from 5 to 30 °C"
        }
    }

    @Test fun `updateHeatingProfile() returns 404 when the profile does not exist`() {
        // Given
        givenUpdateToAntigeloFailsWith(HeatingProfileNotFound(profileId))

        // When
        val response = updateExpecting(status().isNotFound, ANTIGELO)

        // Then
        withClue("the message should contain the id of the missing profile") {
            response.message shouldBe "Heating profile with id '$profileId' is missing!"
        }
    }

    @Test fun `updateHeatingProfile() returns 409 when another profile has the name`() {
        // Given
        givenUpdateToAntigeloFailsWith(HeatingProfileNameConflict)

        // When
        val response = updateExpecting(status().isConflict, ANTIGELO)

        // Then
        withClue("the message should name the profile that already exists") {
            response.message shouldBe "A heating profile 'Antigelo' already exists!"
        }
    }

    @Test fun `updateHeatingProfile() returns 422 with problem detail when intervals overlap`() {
        // Given
        givenUpdateToAntigeloFailsWith(OverlappingIntervals)

        // When
        val response = mockMvc.perform(
            put("/heating/profiles/$profileId")
                .contentType("application/json")
                .authenticated()
                .content(ANTIGELO)
        )
            .andExpect(status().isUnprocessableContent)
            .andReturn().response

        // Then
        withClue("the 422 should be served as application/problem+json") {
            response.contentType shouldBe "application/problem+json"
        }
        withClue("the problem detail should explain the failure and name the path of the request") {
            objectMapper.readTree(response.contentAsString) shouldBe objectMapper.readTree(
                """
                {"type": "about:blank", "title": "Overlapping Intervals", "status": 422,
                 "detail": "The provided heating intervals overlap.", "instance": "/heating/profiles/$profileId"}
                """.trimIndent()
            )
        }
    }

    @Test fun `updateHeatingProfile() returns 500 when persistence fails`() {
        // Given
        givenUpdateToAntigeloFailsWith(HeatingProfileRepositoryError)

        // When
        val response = updateExpecting(status().isInternalServerError, ANTIGELO)

        // Then
        withClue("the message should say that the save failed") {
            response.message shouldBe "Internal server error while saving the heating profile."
        }
    }

    // /// deleteHeatingProfile /////////////////////////////////////////////////////////////////////////////////////////

    @TestFactory fun `deleteHeatingProfile() auth tests`() = authTestSupport.dynamicTestsBy {
        delete("/heating/profiles/$profileId")
    }

    @Test fun `deleteHeatingProfile() returns 204 without a body`() {
        // Given
        every { deleteHeatingProfileUseCase.execute(profileId) } returns Unit.right()

        // When
        val response = mockMvc.perform(delete("/heating/profiles/$profileId").authenticated())

        // Then
        response.andExpect(status().isNoContent).andReturn().response.contentAsString shouldBe ""
    }

    @Test fun `deleteHeatingProfile() returns 404 when the profile does not exist`() {
        // Given
        every { deleteHeatingProfileUseCase.execute(profileId) } returns HeatingProfileNotFound(profileId).left()

        // When
        val response = deleteExpecting(status().isNotFound)

        // Then
        withClue("the message should contain the id of the missing profile") {
            response.message shouldBe "Heating profile with id '$profileId' is missing!"
        }
    }

    @TestFactory fun `deleteHeatingProfile() returns 409 when an area follows the profile`() = listOf(
        Triple(
            "every area is named",
            listOf("Camera", "Soggiorno"),
            "Heating profile with id '$profileId' is in use by the areas: Camera, Soggiorno"
        ),
        Triple(
            "no area is named when the last one stopped following the profile during the request",
            emptyList(),
            "Heating profile with id '$profileId' was in use during the request, try again"
        ),
    ).map { (case, areaNames, message) ->
        dynamicTest(case) {
            // Given
            every { deleteHeatingProfileUseCase.execute(profileId) } returns
                HeatingProfileFollowedByAreas(areaNames).left()

            // When
            val response = deleteExpecting(status().isConflict)

            // Then
            withClue("the message should say why the profile is not deleted") { response.message shouldBe message }
        }
    }

    @Test fun `deleteHeatingProfile() returns 500 when persistence fails`() {
        // Given
        every { deleteHeatingProfileUseCase.execute(profileId) } returns HeatingProfileDeletionStorageFailure.left()

        // When
        val response = deleteExpecting(status().isInternalServerError)

        // Then
        withClue("the message should say that the deletion failed") {
            response.message shouldBe "Internal server error while deleting the heating profile."
        }
    }

    // /// getHeatingProfiles ///////////////////////////////////////////////////////////////////////////////////////////

    @TestFactory fun `getHeatingProfiles() auth tests`() = authTestSupport.dynamicTestsBy {
        get("/heating/profiles")
    }

    @Test fun `getHeatingProfiles() returns 200 with the profiles in the order of the use case`() {
        // Given
        val frostProtection = aHeatingProfile(name = "antigelo", defaultTemperature = Temperature.of("7"))
        val work = aHeatingProfile(name = "Lavoro", defaultTemperature = Temperature.of("18.5"))
        every { getHeatingProfilesUseCase.execute() } returns
            listOf(frostProtection, work).map(HeatingProfileView::from).right()

        // When
        val responseBody = mockMvc.perform(get("/heating/profiles").authenticated())
            .andExpect(status().isOk)
            .andReturn().response.contentAsString

        // Then
        withClue("the body should be an array with each profile, its id and its schedule") {
            objectMapper.readTree(responseBody) shouldBe objectMapper.readTree(
                """
                [
                    {"id": "${frostProtection.uuid}", "name": "antigelo", "defaultTemperature": 7, "intervals": []},
                    {"id": "${work.uuid}", "name": "Lavoro", "defaultTemperature": 18.5, "intervals": []}
                ]
                """.trimIndent()
            )
        }
    }

    @Test fun `getHeatingProfiles() returns 500 when persistence fails`() {
        // Given
        every { getHeatingProfilesUseCase.execute() } returns HeatingProfileRetrievalStorageFailure.left()

        // When
        val responseBody = mockMvc.perform(get("/heating/profiles").authenticated())
            .andExpect(status().isInternalServerError)
            .andReturn().response.contentAsString

        // Then
        withClue("the message should say that the read failed") {
            objectMapper.readValue(responseBody, MessageResponse::class.java).message shouldBe
                "Internal server error while retrieving the heating profiles."
        }
    }

    private fun givenCreationOfAntigeloFailsWith(failure: HeatingProfileCreationFailure) {
        every {
            createHeatingProfileUseCase.execute(HeatingProfileName.of("Antigelo"), Temperature.of("7"), emptyList())
        } returns failure.left()
    }

    private fun givenUpdateToAntigeloFailsWith(failure: HeatingProfileUpdateFailure) {
        every {
            updateHeatingProfileUseCase.execute(
                profileId,
                HeatingProfileName.of("Antigelo"),
                Temperature.of("7"),
                emptyList()
            )
        } returns failure.left()
    }

    private fun createExpecting(expectedStatus: ResultMatcher, body: String): MessageResponse =
        sendExpecting(expectedStatus, post("/heating/profiles"), body)

    private fun updateExpecting(expectedStatus: ResultMatcher, body: String): MessageResponse =
        sendExpecting(expectedStatus, put("/heating/profiles/$profileId"), body)

    private fun deleteExpecting(expectedStatus: ResultMatcher): MessageResponse {
        val responseBody = mockMvc.perform(delete("/heating/profiles/$profileId").authenticated())
            .andExpect(expectedStatus)
            .andReturn().response.contentAsString
        return objectMapper.readValue(responseBody, MessageResponse::class.java)
    }

    private fun sendExpecting(
        expectedStatus: ResultMatcher,
        request: MockHttpServletRequestBuilder,
        body: String
    ): MessageResponse {
        val responseBody = mockMvc.perform(
            request
                .contentType("application/json")
                .authenticated()
                .content(body)
        )
            .andExpect(expectedStatus)
            .andReturn().response.contentAsString
        return objectMapper.readValue(responseBody, MessageResponse::class.java)
    }
}
