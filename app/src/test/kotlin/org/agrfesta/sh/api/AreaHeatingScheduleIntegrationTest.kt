package org.agrfesta.sh.api

import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.comparables.shouldBeEqualComparingTo
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.restassured.RestAssured.given
import org.agrfesta.sh.api.controllers.HeatingScheduleResponse
import org.agrfesta.sh.api.controllers.authenticated
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.AreaHeatingProfilesRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingProfilesRepository
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.domain.aHeatingProfile
import org.agrfesta.sh.api.domain.aTemperatureInterval
import org.agrfesta.sh.api.domain.anArea
import org.junit.jupiter.api.Test
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SUNDAY
import java.time.LocalTime
import java.util.UUID

class AreaHeatingScheduleIntegrationTest(
    private val areasRepository: AreasRepository,
    private val heatingProfilesRepository: HeatingProfilesRepository,
    private val areaHeatingProfilesRepository: AreaHeatingProfilesRepository
) : AbstractIntegrationTest() {

    @Test fun `getHeatingSchedule() returns 200 with the schedule of the followed profile, in week order`() {
        // Given
        val area = anArea()
        areasRepository.save(area)
        val profile = aHeatingProfile(
            defaultTemperature = Temperature.of("19"),
            intervals = setOf(
                aTemperatureInterval(
                    startTime = LocalTime.of(6, 0),
                    endTime = LocalTime.of(7, 0),
                    days = setOf(SUNDAY)
                ),
                aTemperatureInterval(
                    startTime = LocalTime.of(7, 0),
                    endTime = LocalTime.of(9, 0),
                    days = setOf(FRIDAY, MONDAY)
                )
            )
        )
        heatingProfilesRepository.create(profile).shouldBeRight()
        areaHeatingProfilesRepository.assign(area.uuid, profile.uuid).shouldBeRight()

        // When
        val response = getSchedule(area.uuid)

        // Then
        withClue("the default temperature should be the one of the profile") {
            response.defaultTemperature shouldBeEqualComparingTo Temperature.of("19").value
        }
        withClue("intervals should be sorted by first day then start time, each with its days in week order") {
            response.intervals.map { it.startTime to it.days } shouldBe listOf(
                "07:00" to listOf("MONDAY", "FRIDAY"),
                "06:00" to listOf("SUNDAY")
            )
        }
    }

    @Test fun `getHeatingSchedule() returns 200 with default empty structure when the area follows no profile`() {
        val area = anArea()
        areasRepository.save(area)

        val response = getSchedule(area.uuid)

        response.defaultTemperature.shouldNotBeNull()
        response.intervals shouldHaveSize 0
    }

    private fun getSchedule(areaId: UUID): HeatingScheduleResponse =
        given()
            .authenticated()
            .`when`()
            .get("/areas/$areaId/heating-schedule")
            .then()
            .statusCode(200)
            .extract()
            .`as`(HeatingScheduleResponse::class.java)
}
