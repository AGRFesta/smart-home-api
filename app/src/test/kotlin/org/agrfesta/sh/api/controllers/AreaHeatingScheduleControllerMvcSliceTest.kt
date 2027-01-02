package org.agrfesta.sh.api.controllers

import arrow.core.left
import arrow.core.right
import com.ninjasquad.springmockk.MockkBean
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.comparables.shouldBeEqualComparingTo
import io.kotest.matchers.shouldBe
import io.mockk.every
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.GetHeatingScheduleUseCase
import org.agrfesta.sh.api.core.application.readmodels.areas.HeatingScheduleView
import org.agrfesta.sh.api.core.application.readmodels.areas.IntervalView
import org.agrfesta.sh.api.core.domain.areas.TemperatureInterval.Companion.INTERVAL_TIME_FORMAT
import org.agrfesta.sh.api.core.domain.failures.AreaNotFound
import org.agrfesta.sh.api.core.domain.failures.HeatingScheduleRetrievalStorageFailure
import org.agrfesta.sh.api.core.serialization.JacksonConfiguration
import org.agrfesta.sh.api.domain.aScheduleTemperature
import org.agrfesta.sh.api.security.SecurityConfig
import org.agrfesta.test.mothers.aDailyTime
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Import
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.TestConstructor
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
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
    @MockkBean private val getHeatingScheduleUseCase: GetHeatingScheduleUseCase
) {
    private val authTestSupport = AuthTestSupport(mockMvc, objectMapper)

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
}
