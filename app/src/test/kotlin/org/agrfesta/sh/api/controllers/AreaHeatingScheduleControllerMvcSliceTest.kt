package org.agrfesta.sh.api.controllers

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.ninjasquad.springmockk.MockkBean
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.comparables.shouldBeEqualComparingTo
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.mockk.every
import io.mockk.slot
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.DeleteHeatingScheduleUseCase
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.GetHeatingScheduleUseCase
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.ReplaceHeatingScheduleUseCase
import org.agrfesta.sh.api.core.application.readmodels.areas.HeatingScheduleView
import org.agrfesta.sh.api.core.application.readmodels.areas.IntervalView
import org.agrfesta.sh.api.core.domain.areas.TemperatureInterval
import org.agrfesta.sh.api.core.domain.areas.TemperatureInterval.Companion.INTERVAL_TIME_FORMAT
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.failures.AreaNotFound
import org.agrfesta.sh.api.core.domain.failures.HeatingScheduleDeletionStorageFailure
import org.agrfesta.sh.api.core.domain.failures.HeatingScheduleRepositoryError
import org.agrfesta.sh.api.core.domain.failures.HeatingScheduleRetrievalStorageFailure
import org.agrfesta.sh.api.core.domain.failures.OverlappingIntervals
import org.agrfesta.sh.api.core.domain.failures.ScheduleTemperatureOutOfRange
import org.agrfesta.sh.api.core.domain.failures.TemperatureSettingCreationFailure
import org.agrfesta.sh.api.core.serialization.JacksonConfiguration
import org.agrfesta.sh.api.domain.aScheduleTemperature
import org.agrfesta.sh.api.security.SecurityConfig
import org.agrfesta.test.mothers.aDailyTime
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Import
import org.springframework.http.ProblemDetail
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.TestConstructor
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.ObjectMapper
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.util.*

@WebMvcTest(AreaHeatingScheduleController::class)
@Import(SecurityConfig::class, JacksonConfiguration::class)
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
@ActiveProfiles("test")
class AreaHeatingScheduleControllerMvcSliceTest(
    private val mockMvc: MockMvc,
    private val objectMapper: ObjectMapper,
    @MockkBean private val deleteHeatingScheduleUseCase: DeleteHeatingScheduleUseCase,
    @MockkBean private val replaceHeatingScheduleUseCase: ReplaceHeatingScheduleUseCase,
    @MockkBean private val getHeatingScheduleUseCase: GetHeatingScheduleUseCase
) {
    private val authTestSupport = AuthTestSupport(mockMvc, objectMapper)

    // /// getHeatingSchedule ///////////////////////////////////////////////////////////////////////////////////////////

    @TestFactory fun `getHeatingSchedule() auth tests`() = authTestSupport.dynamicTestsBy {
        get("/areas/${UUID.randomUUID()}/heating-schedule")
    }

    @Test fun `getHeatingSchedule() returns 200 with schedule when area has a heating schedule`() {
        val areaId = UUID.randomUUID()
        val returnedInterval = IntervalView(
            temperature = aScheduleTemperature(),
            startTime = aDailyTime(hour = 8),
            endTime = aDailyTime(hour = 22),
            days = listOf(MONDAY, FRIDAY)
        )
        val returnedSchedule = HeatingScheduleView(
            defaultTemperature = aScheduleTemperature(),
            intervals = listOf(returnedInterval)
        )
        every { getHeatingScheduleUseCase.execute(areaId) } returns returnedSchedule.right()

        val responseBody: String = mockMvc.perform(
            get("/areas/$areaId/heating-schedule").authenticated()
        )
            .andExpect(status().isOk)
            .andReturn().response.contentAsString

        val formatter = java.time.format.DateTimeFormatter.ofPattern(INTERVAL_TIME_FORMAT)
        val response: HeatingScheduleResponse = objectMapper
            .readValue(responseBody, HeatingScheduleResponse::class.java)
        response.defaultTemperature shouldBe returnedSchedule.defaultTemperature.value
        response.intervals shouldHaveSize 1
        response.intervals[0].temperature shouldBe returnedInterval.temperature.value
        response.intervals[0].startTime shouldBe returnedInterval.startTime.format(formatter)
        response.intervals[0].endTime shouldBe returnedInterval.endTime.format(formatter)
    }

    @Test fun `getHeatingSchedule() returns the days of each interval by name`() {
        // Given
        val areaId = UUID.randomUUID()
        val returnedInterval = IntervalView(
            temperature = aScheduleTemperature(),
            startTime = aDailyTime(hour = 7),
            endTime = aDailyTime(hour = 9),
            days = listOf(MONDAY, FRIDAY)
        )
        every { getHeatingScheduleUseCase.execute(areaId) } returns
            HeatingScheduleView(aScheduleTemperature(), listOf(returnedInterval)).right()

        // When
        val responseBody: String = mockMvc.perform(
            get("/areas/$areaId/heating-schedule").authenticated()
        )
            .andExpect(status().isOk)
            .andReturn().response.contentAsString

        // Then
        val days = objectMapper.readTree(responseBody)["intervals"][0]["days"]
        withClue("the interval should carry its days as names, in the order of the view") {
            days?.values()?.map { it.asString() } shouldBe listOf("MONDAY", "FRIDAY")
        }
    }

    @Test fun `getHeatingSchedule() returns 200 with empty default structure when area has no schedule`() {
        val areaId = UUID.randomUUID()
        every { getHeatingScheduleUseCase.execute(areaId) } returns null.right()

        val responseBody: String = mockMvc.perform(
            get("/areas/$areaId/heating-schedule").authenticated()
        )
            .andExpect(status().isOk)
            .andReturn().response.contentAsString

        val response: HeatingScheduleResponse = objectMapper
            .readValue(responseBody, HeatingScheduleResponse::class.java)
        response.defaultTemperature shouldBeEqualComparingTo AreaHeatingScheduleController.DEFAULT_TEMPERATURE
        response.intervals shouldHaveSize 0
    }

    @Test fun `getHeatingSchedule() returns 404 when area is not found`() {
        val areaId = UUID.randomUUID()
        every { getHeatingScheduleUseCase.execute(areaId) } returns AreaNotFound(areaId).left()

        val responseBody: String = mockMvc.perform(
            get("/areas/$areaId/heating-schedule").authenticated()
        )
            .andExpect(status().isNotFound)
            .andReturn().response.contentAsString

        val response: MessageResponse = objectMapper.readValue(responseBody, MessageResponse::class.java)
        response.message shouldBe "Area with id '$areaId' is missing!"
    }

    @Test fun `getHeatingSchedule() returns 500 when persistence fails`() {
        val areaId = UUID.randomUUID()
        every { getHeatingScheduleUseCase.execute(areaId) } returns
            HeatingScheduleRetrievalStorageFailure.left()

        val responseBody: String = mockMvc.perform(
            get("/areas/$areaId/heating-schedule").authenticated()
        )
            .andExpect(status().isInternalServerError)
            .andReturn().response.contentAsString

        val response: MessageResponse = objectMapper.readValue(responseBody, MessageResponse::class.java)
        response.message shouldBe "Internal server error while retrieving heating schedule."
    }

    // /// replaceHeatingSchedule ///////////////////////////////////////////////////////////////////////////////////////

    @TestFactory fun `replaceHeatingSchedule() auth tests`() = authTestSupport.dynamicTestsBy {
        val temp = aScheduleTemperature().value
        put("/areas/${UUID.randomUUID()}/heating-schedule")
            .contentType("application/json")
            .content("""{"defaultTemperature": $temp, "intervals": []}""")
    }

    @Test fun `replaceHeatingSchedule() returns 422 with problem detail when intervals overlap`() {
        val areaId = UUID.randomUUID()
        val temp = aScheduleTemperature().value
        every { replaceHeatingScheduleUseCase.execute(any(), any(), any()) } returns OverlappingIntervals.left()

        val responseBody: String = mockMvc.perform(
            put("/areas/$areaId/heating-schedule")
                .contentType("application/json")
                .authenticated()
                .content("""{"defaultTemperature": $temp, "intervals": []}""")
        )
            .andExpect(status().isUnprocessableContent)
            .andReturn().response.contentAsString

        val problem: ProblemDetail = objectMapper.readValue(responseBody, ProblemDetail::class.java)
        problem.status shouldBe 422
        problem.title shouldBe "Overlapping Intervals"
    }

    @Test fun `replaceHeatingSchedule() writes the 422 as an RFC 9457 problem detail with type about blank`() {
        // Given
        val areaId = UUID.randomUUID()
        val temp = aScheduleTemperature().value
        every { replaceHeatingScheduleUseCase.execute(any(), any(), any()) } returns OverlappingIntervals.left()

        // When
        val response = mockMvc.perform(
            put("/areas/$areaId/heating-schedule")
                .contentType("application/json")
                .authenticated()
                .content("""{"defaultTemperature": $temp, "intervals": []}""")
        )
            .andExpect(status().isUnprocessableContent)
            .andReturn().response

        // Then
        withClue("the 422 should be served as application/problem+json") {
            response.contentType shouldBe "application/problem+json"
        }
        val body = objectMapper.readTree(response.contentAsString)
        withClue("type should be the string about:blank, as docs/api/areas.md documents") {
            body["type"].textValue() shouldBe "about:blank"
        }
        withClue("title should name the failure") {
            body["title"].textValue() shouldBe "Overlapping Intervals"
        }
        withClue("status should repeat the HTTP status as an integer") {
            body["status"].isIntegralNumber shouldBe true
            body["status"].intValue() shouldBe 422
        }
        withClue("detail should explain the failure") {
            body["detail"].textValue() shouldBe "The provided heating intervals overlap."
        }
        withClue("instance should be the path of the request") {
            body["instance"].textValue() shouldBe "/areas/$areaId/heating-schedule"
        }
    }

    @Test fun `replaceHeatingSchedule() returns 400 when the default temperature is out of range`() {
        // Given
        val outOfRange = ScheduleTemperatureOutOfRange(Temperature.of("200"))

        // When
        val response = replaceExpectingBadRequest(useCaseOutcome = outOfRange.left())

        // Then
        withClue("the message should contain the rejected value and the two limits") {
            response.message shouldBe "Invalid schedule temperature 200, expected from 5 to 30 °C"
        }
    }

    @Test fun `replaceHeatingSchedule() returns 400 when the temperature of an interval is out of range`() {
        // Given
        val interval = """{"temperature": 200, "startTime": "07:00", "endTime": "09:00", "days": ["MONDAY"]}"""

        // When
        val response = replaceExpectingBadRequest(interval)

        // Then
        withClue("the message should contain the rejected value and the two limits") {
            response.message shouldBe "Invalid schedule temperature 200, expected from 5 to 30 °C"
        }
    }

    @Test fun `replaceHeatingSchedule() returns 400 when an interval starts and ends at the same time`() {
        // Given
        val temp = aScheduleTemperature().value
        val interval = """{"temperature": $temp, "startTime": "07:00", "endTime": "07:00", "days": ["MONDAY"]}"""

        // When
        val response = replaceExpectingBadRequest(interval)

        // Then
        withClue("the message should say that an interval starts and ends at the same time") {
            response.message shouldContain "starts and ends at the same time"
        }
    }

    @Test fun `replaceHeatingSchedule() returns 400 when a same-time interval follows a valid one`() {
        // Given
        val temp = aScheduleTemperature().value
        val valid = """{"temperature": $temp, "startTime": "07:00", "endTime": "09:00", "days": ["MONDAY"]}"""
        val sameTime = """{"temperature": $temp, "startTime": "07:00", "endTime": "07:00", "days": ["MONDAY"]}"""

        // When
        val response = replaceExpectingBadRequest(valid, sameTime, useCaseOutcome = OverlappingIntervals.left())

        // Then
        withClue("the same-time interval should be rejected before the overlap check") {
            response.message shouldContain "starts and ends at the same time"
        }
    }

    @Test fun `replaceHeatingSchedule() returns 400 when a same-time interval precedes a valid one`() {
        // Given
        val temp = aScheduleTemperature().value
        val sameTime = """{"temperature": $temp, "startTime": "07:00", "endTime": "07:00", "days": ["MONDAY"]}"""
        val valid = """{"temperature": $temp, "startTime": "07:00", "endTime": "09:00", "days": ["MONDAY"]}"""

        // When
        val response = replaceExpectingBadRequest(sameTime, valid, useCaseOutcome = OverlappingIntervals.left())

        // Then
        withClue("the same-time interval should be rejected before the overlap check") {
            response.message shouldContain "starts and ends at the same time"
        }
    }

    @Test fun `replaceHeatingSchedule() returns 400 when an interval declares a day that does not exist`() {
        // Given
        val areaId = UUID.randomUUID()
        val temp = aScheduleTemperature().value
        every { replaceHeatingScheduleUseCase.execute(any(), any(), any()) } returns
            HeatingScheduleView(aScheduleTemperature(), emptyList()).right()

        // When
        val responseBody: String = mockMvc.perform(
            put("/areas/$areaId/heating-schedule")
                .contentType("application/json")
                .authenticated()
                .content(
                    """
                    {"defaultTemperature": $temp, "intervals": [
                        {"temperature": $temp, "startTime": "07:00", "endTime": "09:00",
                         "days": ["MONDAY", "FUNDAY"]}
                    ]}
                    """.trimIndent()
                )
        )
            .andExpect(status().isBadRequest)
            .andReturn().response.contentAsString

        // Then
        val response: MessageResponse = objectMapper.readValue(responseBody, MessageResponse::class.java)
        withClue("the message should name the day that does not exist") {
            response.message shouldContain "FUNDAY"
        }
    }

    @Test fun `replaceHeatingSchedule() returns 400 when an interval does not declare its days`() {
        // Given
        val temp = aScheduleTemperature().value
        val interval = """{"temperature": $temp, "startTime": "07:00", "endTime": "09:00"}"""

        // When
        val response = replaceExpectingBadRequest(interval)

        // Then
        withClue("the message should say that an interval declares at least one day") {
            response.message shouldContain "at least one day"
        }
    }

    @Test fun `replaceHeatingSchedule() returns 400 when an interval declares no day`() {
        // Given
        val temp = aScheduleTemperature().value
        val interval = """{"temperature": $temp, "startTime": "07:00", "endTime": "09:00", "days": []}"""

        // When
        val response = replaceExpectingBadRequest(interval)

        // Then
        withClue("the message should say that an interval declares at least one day") {
            response.message shouldContain "at least one day"
        }
    }

    @Test fun `replaceHeatingSchedule() returns 400 when an interval declares a null day`() {
        // Given
        val temp = aScheduleTemperature().value
        val interval = """{"temperature": $temp, "startTime": "07:00", "endTime": "09:00", "days": [null]}"""

        // When
        val response = replaceExpectingBadRequest(interval)

        // Then
        withClue("the message should say that the day is invalid") {
            response.message shouldContain "Invalid day"
        }
    }

    @Test fun `replaceHeatingSchedule() passes the days to the use case whatever their case and repetitions`() {
        // Given
        val areaId = UUID.randomUUID()
        val temp = aScheduleTemperature().value
        val intervals = slot<Collection<TemperatureInterval>>()
        every { replaceHeatingScheduleUseCase.execute(any(), any(), capture(intervals)) } returns
            HeatingScheduleView(aScheduleTemperature(), emptyList()).right()

        // When
        mockMvc.perform(
            put("/areas/$areaId/heating-schedule")
                .contentType("application/json")
                .authenticated()
                .content(
                    """
                    {"defaultTemperature": $temp, "intervals": [
                        {"temperature": $temp, "startTime": "07:00", "endTime": "09:00",
                         "days": ["friday", "Monday", "MONDAY"]}
                    ]}
                    """.trimIndent()
                )
        )
            .andExpect(status().isOk)

        // Then
        withClue("the use case should receive monday and friday, once each") {
            intervals.captured.single().days shouldBe setOf(MONDAY, FRIDAY)
        }
    }

    @Test fun `replaceHeatingSchedule() passes the days to the use case whatever the spaces around them`() {
        // Given
        val areaId = UUID.randomUUID()
        val temp = aScheduleTemperature().value
        val intervals = slot<Collection<TemperatureInterval>>()
        every { replaceHeatingScheduleUseCase.execute(any(), any(), capture(intervals)) } returns
            HeatingScheduleView(aScheduleTemperature(), emptyList()).right()

        // When
        mockMvc.perform(
            put("/areas/$areaId/heating-schedule")
                .contentType("application/json")
                .authenticated()
                .content(
                    """
                    {"defaultTemperature": $temp, "intervals": [
                        {"temperature": $temp, "startTime": "07:00", "endTime": "09:00",
                         "days": [" Monday", "FRIDAY "]}
                    ]}
                    """.trimIndent()
                )
        )
            .andExpect(status().isOk)

        // Then
        withClue("the use case should receive monday and friday without the spaces around them") {
            intervals.captured.single().days shouldBe setOf(MONDAY, FRIDAY)
        }
    }

    @Test fun `replaceHeatingSchedule() returns 404 when area is not found`() {
        val areaId = UUID.randomUUID()
        val temp = aScheduleTemperature().value
        every { replaceHeatingScheduleUseCase.execute(any(), any(), any()) } returns AreaNotFound(areaId).left()

        val responseBody: String = mockMvc.perform(
            put("/areas/$areaId/heating-schedule")
                .contentType("application/json")
                .authenticated()
                .content("""{"defaultTemperature": $temp, "intervals": []}""")
        )
            .andExpect(status().isNotFound)
            .andReturn().response.contentAsString

        val response: MessageResponse = objectMapper.readValue(responseBody, MessageResponse::class.java)
        response.message shouldBe "Area with id '$areaId' is missing!"
    }

    @Test fun `replaceHeatingSchedule() returns 500 when persistence fails`() {
        val areaId = UUID.randomUUID()
        val temp = aScheduleTemperature().value
        every { replaceHeatingScheduleUseCase.execute(any(), any(), any()) } returns
            HeatingScheduleRepositoryError.left()

        val responseBody: String = mockMvc.perform(
            put("/areas/$areaId/heating-schedule")
                .contentType("application/json")
                .authenticated()
                .content("""{"defaultTemperature": $temp, "intervals": []}""")
        )
            .andExpect(status().isInternalServerError)
            .andReturn().response.contentAsString

        val response: MessageResponse = objectMapper.readValue(responseBody, MessageResponse::class.java)
        response.message shouldBe "Internal server error while saving heating schedule."
    }

    @Test fun `replaceHeatingSchedule() returns 200 with updated schedule on success`() {
        val areaId = UUID.randomUUID()
        val temp = aScheduleTemperature().value
        val returnedInterval = IntervalView(
            temperature = aScheduleTemperature(),
            startTime = aDailyTime(hour = 8),
            endTime = aDailyTime(hour = 22),
            days = listOf(MONDAY, FRIDAY)
        )
        val returnedSchedule = HeatingScheduleView(
            defaultTemperature = aScheduleTemperature(),
            intervals = listOf(returnedInterval)
        )
        every { replaceHeatingScheduleUseCase.execute(any(), any(), any()) } returns returnedSchedule.right()

        val responseBody: String = mockMvc.perform(
            put("/areas/$areaId/heating-schedule")
                .contentType("application/json")
                .authenticated()
                .content(
                    """
                    {
                        "defaultTemperature": $temp,
                        "intervals": [
                            {"temperature": $temp, "startTime": "08:00", "endTime": "22:00", "days": ["MONDAY"]}
                            ]}
                    """.trimIndent()
                )
        )
            .andExpect(status().isOk)
            .andReturn().response.contentAsString

        val formatter = java.time.format.DateTimeFormatter.ofPattern(INTERVAL_TIME_FORMAT)
        val response: HeatingScheduleResponse = objectMapper
            .readValue(responseBody, HeatingScheduleResponse::class.java)
        response.defaultTemperature shouldBe returnedSchedule.defaultTemperature.value
        response.intervals shouldHaveSize 1
        response.intervals[0].temperature shouldBe returnedInterval.temperature.value
        response.intervals[0].startTime shouldBe returnedInterval.startTime.format(formatter)
        response.intervals[0].endTime shouldBe returnedInterval.endTime.format(formatter)
    }

    // /// deleteHeatingSchedule ///////////////////////////////////////////////////////////////////////////////////////

    @TestFactory fun `deleteHeatingSchedule() auth tests`() = authTestSupport.dynamicTestsBy {
        delete("/areas/${UUID.randomUUID()}/heating-schedule")
    }

    @Test fun `deleteHeatingSchedule() returns 204 on success`() {
        val areaId = UUID.randomUUID()
        every { deleteHeatingScheduleUseCase.execute(areaId) } returns Unit.right()

        mockMvc.perform(
            delete("/areas/$areaId/heating-schedule").authenticated()
        )
            .andExpect(status().isNoContent)
    }

    @Test fun `deleteHeatingSchedule() returns 404 when area is not found`() {
        val areaId = UUID.randomUUID()
        every { deleteHeatingScheduleUseCase.execute(areaId) } returns AreaNotFound(areaId).left()

        val responseBody: String = mockMvc.perform(
            delete("/areas/$areaId/heating-schedule").authenticated()
        )
            .andExpect(status().isNotFound)
            .andReturn().response.contentAsString

        val response: MessageResponse = objectMapper.readValue(responseBody, MessageResponse::class.java)
        response.message shouldBe "Area with id '$areaId' is missing!"
    }

    @Test fun `deleteHeatingSchedule() returns 500 when persistence fails`() {
        val areaId = UUID.randomUUID()
        every { deleteHeatingScheduleUseCase.execute(areaId) } returns
            HeatingScheduleDeletionStorageFailure.left()

        val responseBody: String = mockMvc.perform(
            delete("/areas/$areaId/heating-schedule").authenticated()
        )
            .andExpect(status().isInternalServerError)
            .andReturn().response.contentAsString

        val response: MessageResponse = objectMapper.readValue(responseBody, MessageResponse::class.java)
        response.message shouldBe "Internal server error while deleting heating schedule."
    }

    // //////////////////////////////////////////////////////////////////////////////////////////////////////////////////

    /** Sends a PUT whose only interval is [interval], expects 400 and returns its body. */
    private fun replaceExpectingBadRequest(
        vararg intervals: String,
        useCaseOutcome: Either<TemperatureSettingCreationFailure, HeatingScheduleView> =
            HeatingScheduleView(aScheduleTemperature(), emptyList()).right()
    ): MessageResponse {
        every { replaceHeatingScheduleUseCase.execute(any(), any(), any()) } returns useCaseOutcome
        val defaultTemperature = aScheduleTemperature().value
        val body = """{"defaultTemperature": $defaultTemperature, "intervals": [${intervals.joinToString()}]}"""
        val responseBody = mockMvc.perform(
            put("/areas/${UUID.randomUUID()}/heating-schedule")
                .contentType("application/json")
                .authenticated()
                .content(body)
        )
            .andExpect(status().isBadRequest)
            .andReturn().response.contentAsString
        return objectMapper.readValue(responseBody, MessageResponse::class.java)
    }
}
