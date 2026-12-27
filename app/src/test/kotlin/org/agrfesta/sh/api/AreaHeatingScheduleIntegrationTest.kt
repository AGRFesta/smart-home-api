package org.agrfesta.sh.api

import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.comparables.shouldBeEqualComparingTo
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.restassured.RestAssured.given
import io.restassured.http.ContentType
import org.agrfesta.sh.api.controllers.HeatingScheduleResponse
import org.agrfesta.sh.api.controllers.authenticated
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.settings.TemperatureSettingsRepository
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.domain.aScheduleTemperature
import org.agrfesta.sh.api.domain.aTemperatureInterval
import org.agrfesta.sh.api.domain.anArea
import org.agrfesta.sh.api.domain.anAreaTemperatureSetting
import org.agrfesta.test.mothers.aDailyTime
import org.junit.jupiter.api.Test

class AreaHeatingScheduleIntegrationTest(
    private val areasRepository: AreasRepository,
    private val temperatureSettingsRepository: TemperatureSettingsRepository
) : AbstractIntegrationTest() {

    // /// GET /areas/{areaId}/heating-schedule /////////////////////////////////////////////////////////////////////////

    @Test fun `getHeatingSchedule() returns 200 with schedule when area has a heating schedule`() {
        val area = anArea()
        areasRepository.save(area)
        val defaultTemperature = aScheduleTemperature()
        temperatureSettingsRepository.createSetting(
            anAreaTemperatureSetting(
                areaId = area.uuid,
                defaultTemperature = defaultTemperature,
                temperatureSchedule = setOf(
                    aTemperatureInterval(startTime = aDailyTime(hour = 8), endTime = aDailyTime(hour = 10)),
                    aTemperatureInterval(startTime = aDailyTime(hour = 12), endTime = aDailyTime(hour = 14))
                )
            )
        )

        val response = given()
            .authenticated()
            .`when`()
            .get("/areas/${area.uuid}/heating-schedule")
            .then()
            .statusCode(200)
            .extract()
            .`as`(HeatingScheduleResponse::class.java)

        response.defaultTemperature shouldBeEqualComparingTo defaultTemperature.value
        response.intervals shouldHaveSize 2
    }

    @Test fun `getHeatingSchedule() returns 200 with default empty structure when area has no schedule`() {
        val area = anArea()
        areasRepository.save(area)

        val response = given()
            .authenticated()
            .`when`()
            .get("/areas/${area.uuid}/heating-schedule")
            .then()
            .statusCode(200)
            .extract()
            .`as`(HeatingScheduleResponse::class.java)

        response.defaultTemperature.shouldNotBeNull()
        response.intervals shouldHaveSize 0
    }

    // /// PUT /areas/{areaId}/heating-schedule /////////////////////////////////////////////////////////////////////////

    @Test fun `replaceHeatingSchedule() creates schedule and returns 200 with interval IDs`() {
        val area = anArea()
        areasRepository.save(area)
        val defaultTemperature = aScheduleTemperature()

        val response = given()
            .contentType(ContentType.JSON)
            .authenticated()
            .body(
                """
                {
                    "defaultTemperature": ${defaultTemperature.value},
                    "intervals": [
                        {"temperature": ${aScheduleTemperature().value}, "startTime": "08:00", "endTime": "10:00",
                         "days": ["MONDAY"]},
                        {"temperature": ${aScheduleTemperature().value}, "startTime": "12:00", "endTime": "14:00",
                         "days": ["MONDAY"]}
                    ]
                }
                """.trimIndent()
            )
            .`when`()
            .put("/areas/${area.uuid}/heating-schedule")
            .then()
            .statusCode(200)
            .extract()
            .`as`(HeatingScheduleResponse::class.java)

        response.defaultTemperature shouldBeEqualComparingTo defaultTemperature.value
        response.intervals shouldHaveSize 2

        val saved = temperatureSettingsRepository.findAreaSetting(area.uuid).getOrNull().shouldNotBeNull()
        saved.defaultTemperature shouldBe defaultTemperature
        saved.temperatureSchedule shouldHaveSize 2
    }

    @Test fun `replaceHeatingSchedule() stores the days that getHeatingSchedule() returns in canonical order`() {
        // Given
        val area = anArea()
        areasRepository.save(area)

        // When
        given()
            .contentType(ContentType.JSON)
            .authenticated()
            .body(
                """
                {
                    "defaultTemperature": 19.0,
                    "intervals": [
                        {"temperature": 21.0, "startTime": "07:00", "endTime": "09:00",
                         "days": ["friday", "Monday", "MONDAY"]},
                        {"temperature": 20.0, "startTime": "06:00", "endTime": "07:00", "days": ["SUNDAY"]},
                        {"temperature": 18.0, "startTime": "22:00", "endTime": "23:00", "days": ["MONDAY"]}
                    ]
                }
                """.trimIndent()
            )
            .`when`()
            .put("/areas/${area.uuid}/heating-schedule")
            .then()
            .statusCode(200)
        val response = given()
            .authenticated()
            .`when`()
            .get("/areas/${area.uuid}/heating-schedule")
            .then()
            .statusCode(200)
            .extract()
            .`as`(HeatingScheduleResponse::class.java)

        // Then
        withClue("intervals should be sorted by first day then start time, each with its days in week order") {
            response.intervals.map { it.startTime to it.days } shouldBe listOf(
                "07:00" to listOf("MONDAY", "FRIDAY"),
                "22:00" to listOf("MONDAY"),
                "06:00" to listOf("SUNDAY")
            )
        }
    }

    @Test fun `replaceHeatingSchedule() replaces existing schedule`() {
        val area = anArea()
        areasRepository.save(area)
        temperatureSettingsRepository.createSetting(
            anAreaTemperatureSetting(
                areaId = area.uuid,
                temperatureSchedule = setOf(
                    aTemperatureInterval(startTime = aDailyTime(hour = 0), endTime = aDailyTime(hour = 1)),
                    aTemperatureInterval(startTime = aDailyTime(hour = 2), endTime = aDailyTime(hour = 3))
                )
            )
        )
        val newDefaultTemperature = aScheduleTemperature()

        val response = given()
            .contentType(ContentType.JSON)
            .authenticated()
            .body(
                """
                {
                    "defaultTemperature": ${newDefaultTemperature.value},
                    "intervals": []
                }
                """.trimIndent()
            )
            .`when`()
            .put("/areas/${area.uuid}/heating-schedule")
            .then()
            .statusCode(200)
            .extract()
            .`as`(HeatingScheduleResponse::class.java)

        response.defaultTemperature shouldBeEqualComparingTo newDefaultTemperature.value
        response.intervals shouldHaveSize 0

        val saved = temperatureSettingsRepository.findAreaSetting(area.uuid).getOrNull().shouldNotBeNull()
        saved.defaultTemperature shouldBe newDefaultTemperature
        saved.temperatureSchedule shouldHaveSize 0
    }

    @Test fun `replaceHeatingSchedule() keeps the saved schedule when one interval of two is out of range`() {
        // Given
        val area = anArea()
        areasRepository.save(area)
        temperatureSettingsRepository.createSetting(
            anAreaTemperatureSetting(
                areaId = area.uuid,
                defaultTemperature = Temperature.of("18"),
                temperatureSchedule = emptySet()
            )
        )

        // When
        given()
            .contentType(ContentType.JSON)
            .authenticated()
            .body(
                """
                {
                    "defaultTemperature": 19,
                    "intervals": [
                        {"temperature": 21, "startTime": "07:00", "endTime": "09:00", "days": ["MONDAY"]},
                        {"temperature": 200, "startTime": "18:00", "endTime": "22:00", "days": ["MONDAY"]}
                    ]
                }
                """.trimIndent()
            )
            .`when`()
            .put("/areas/${area.uuid}/heating-schedule")
            .then()
            .statusCode(400)
        val response = given()
            .authenticated()
            .`when`()
            .get("/areas/${area.uuid}/heating-schedule")
            .then()
            .statusCode(200)
            .extract()
            .`as`(HeatingScheduleResponse::class.java)

        // Then
        withClue("the default temperature should be the one saved before the rejected request") {
            response.defaultTemperature shouldBeEqualComparingTo Temperature.of("18").value
        }
        withClue("no interval of the rejected request should be saved") {
            response.intervals shouldHaveSize 0
        }
    }

    // /// DELETE /areas/{areaId}/heating-schedule //////////////////////////////////////////////////////////////////////

    @Test fun `deleteHeatingSchedule() deletes schedule and returns 204`() {
        val area = anArea()
        areasRepository.save(area)
        temperatureSettingsRepository.createSetting(anAreaTemperatureSetting(areaId = area.uuid))

        given()
            .authenticated()
            .`when`()
            .delete("/areas/${area.uuid}/heating-schedule")
            .then()
            .statusCode(204)

        temperatureSettingsRepository.findAreaSetting(area.uuid).getOrNull().shouldBe(null)
    }

    // //////////////////////////////////////////////////////////////////////////////////////////////////////////////////
}
