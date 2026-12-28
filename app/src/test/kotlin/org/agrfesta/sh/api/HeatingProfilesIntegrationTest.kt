package org.agrfesta.sh.api

import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.comparables.shouldBeEqualComparingTo
import io.kotest.matchers.shouldBe
import io.restassured.RestAssured.given
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.agrfesta.sh.api.controllers.HeatingProfileResponse
import org.agrfesta.sh.api.controllers.authenticated
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class HeatingProfilesIntegrationTest : AbstractIntegrationTest() {

    @Test fun `getHeatingProfiles() returns the created profiles sorted by name, each with its schedule`() {
        // Given
        val saturday = """{"temperature": 21, "startTime": "08:00", "endTime": "23:00", "days": ["SATURDAY"]}"""
        val created = listOf(
            """{"name": "Weekend", "defaultTemperature": 19, "intervals": [$saturday]}""",
            """{"name": "antigelo", "defaultTemperature": 7, "intervals": []}""",
            """{"name": "Lavoro", "defaultTemperature": 18, "intervals": []}"""
        ).map { create(it).statusCode(201).extract().`as`(HeatingProfileResponse::class.java) }

        // When
        val profiles = listProfiles()

        // Then
        withClue("the list should be sorted by name ignoring case") {
            profiles.map { it.name } shouldContainExactly listOf("antigelo", "Lavoro", "Weekend")
        }
        withClue("each profile should keep the id returned by its creation") {
            profiles.associate { it.name to it.id } shouldBe created.associate { it.name to it.id }
        }
        val weekend = profiles.last()
        withClue("Weekend should keep its default temperature and its interval") {
            weekend.defaultTemperature shouldBeEqualComparingTo BigDecimal("19")
            val interval = weekend.intervals.single()
            interval.temperature shouldBeEqualComparingTo BigDecimal("21")
            interval.startTime shouldBe "08:00"
            interval.endTime shouldBe "23:00"
            interval.days shouldBe listOf("SATURDAY")
        }
    }

    @Test fun `createHeatingProfile() returns 409 and stores nothing when the name is in use`() {
        // Given
        create("""{"name": "Antigelo", "defaultTemperature": 7, "intervals": []}""").statusCode(201)

        // When
        val response = create("""{"name": " ANTIGELO ", "defaultTemperature": 10, "intervals": []}""")

        // Then
        response.statusCode(409)
        withClue("only the first profile should be stored") {
            listProfiles().map { it.name } shouldContainExactly listOf("Antigelo")
        }
    }

    private fun create(body: String): ValidatableResponse =
        given()
            .contentType(ContentType.JSON)
            .authenticated()
            .body(body)
            .`when`()
            .post("/heating/profiles")
            .then()

    private fun listProfiles(): List<HeatingProfileResponse> =
        given()
            .authenticated()
            .`when`()
            .get("/heating/profiles")
            .then()
            .statusCode(200)
            .extract()
            .`as`(Array<HeatingProfileResponse>::class.java)
            .toList()
}
