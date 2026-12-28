package org.agrfesta.sh.api

import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.comparables.shouldBeEqualComparingTo
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.restassured.RestAssured.given
import io.restassured.http.ContentType
import io.restassured.path.json.JsonPath
import org.agrfesta.sh.api.controllers.HeatingProfileResponse
import org.agrfesta.sh.api.controllers.HeatingScheduleResponse
import org.agrfesta.sh.api.controllers.authenticated
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.ActuatorsAssignmentsRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.DevicesRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.settings.TemperatureSettingsRepository
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.devices.DeviceModel
import org.agrfesta.sh.api.core.domain.devices.Provider
import org.agrfesta.sh.api.domain.anActuatorProviderData
import org.agrfesta.sh.api.domain.anArea
import org.agrfesta.sh.api.domain.anAreaTemperatureSetting
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.util.UUID

class AreaHeatingProfileIntegrationTest(
    private val areasRepository: AreasRepository,
    private val devicesRepository: DevicesRepository,
    private val actuatorsAssignmentsRepository: ActuatorsAssignmentsRepository,
    private val temperatureSettingsRepository: TemperatureSettingsRepository
) : AbstractIntegrationTest() {

    @Test fun `assignHeatingProfile() makes the area use the schedule of the profile in place of its own`() {
        // Given
        val areaId = givenAreaWithHeater()
        temperatureSettingsRepository.createSetting(
            anAreaTemperatureSetting(areaId = areaId, defaultTemperature = Temperature.of("19"))
        ).shouldBeRight()
        val frostProtectionId = createProfile(name = "Antigelo", defaultTemperature = "7")

        // When
        assignProfile(areaId, frostProtectionId)

        // Then
        withClue("the area should follow the assigned profile") {
            getJson("/areas/$areaId/heating-profile").getString("profileId") shouldBe frostProtectionId.toString()
        }
        withClue("the schedule of the area should be the one of the profile") {
            given().authenticated().`when`().get("/areas/$areaId/heating-schedule").then().statusCode(200)
                .extract().`as`(HeatingScheduleResponse::class.java)
                .defaultTemperature shouldBeEqualComparingTo BigDecimal("7")
        }
        withClue("the dashboard should show the target of the profile") {
            BigDecimal(getJson("/home").getString("$TARGET.value")) shouldBeEqualComparingTo BigDecimal("7")
        }
    }

    @Test fun `removeHeatingProfile() leaves an area without its own schedule with no profile and no target`() {
        // Given
        val areaId = givenAreaWithHeater()
        assignProfile(areaId, createProfile(name = "Antigelo", defaultTemperature = "7"))

        // When
        given().authenticated().`when`().delete("/areas/$areaId/heating-profile").then().statusCode(204)

        // Then
        withClue("the area should follow no profile") {
            getJson("/areas/$areaId/heating-profile").getString("profileId").shouldBeNull()
        }
        val home = getJson("/home")
        withClue("the dashboard should show no target") {
            home.getString("$TARGET.type") shouldBe "success"
            home.getString("$TARGET.value").shouldBeNull()
        }
    }

    @Test fun `updateHeatingProfile() changes the target of every area that follows the profile`() {
        // Given
        val frostProtectionId = createProfile(name = "Antigelo", defaultTemperature = "7")
        repeat(2) { assignProfile(givenAreaWithHeater(), frostProtectionId) }

        // When
        given()
            .contentType(ContentType.JSON)
            .authenticated()
            .body("""{"name": "Antigelo", "defaultTemperature": 8, "intervals": []}""")
            .`when`()
            .put("/heating/profiles/$frostProtectionId")
            .then()
            .statusCode(200)

        // Then
        withClue("the dashboard should show the new target for both areas") {
            getJson("/home").getList<Any>("areas.measurements.heating.targetTemperature.value")
                .map { BigDecimal(it.toString()).toInt() } shouldContainExactly listOf(8, 8)
        }
    }

    @Test fun `deleteHeatingProfile() deletes a profile only after the deletion of the area that follows it`() {
        // Given
        val livingRoom = anArea(name = "Soggiorno")
        areasRepository.save(livingRoom).shouldBeRight()
        val frostProtectionId = createProfile(name = "Antigelo", defaultTemperature = "7")
        createProfile(name = "Weekend", defaultTemperature = "19")
        assignProfile(livingRoom.uuid, frostProtectionId)

        // When
        val rejection = given().authenticated().`when`().delete("/heating/profiles/$frostProtectionId")
            .then().statusCode(409).extract().body().jsonPath().getString("message")
        val followedAfterRejection = getJson("/areas/${livingRoom.uuid}/heating-profile").getString("profileId")
        val profilesAfterRejection = profileNames()
        given().authenticated().`when`().delete("/areas/${livingRoom.uuid}").then().statusCode(204)
        given().authenticated().`when`().delete("/heating/profiles/$frostProtectionId").then().statusCode(204)

        // Then
        withClue("the 409 should name the area that follows the profile") { rejection shouldContain "Soggiorno" }
        withClue("the rejected deletion should leave the profile listed and followed") {
            followedAfterRejection shouldBe frostProtectionId.toString()
            profilesAfterRejection shouldContainExactly listOf("Antigelo", "Weekend")
        }
        withClue("only the other profile should be listed after the deletion") {
            profileNames() shouldContainExactly listOf("Weekend")
        }
    }

    private fun profileNames(): List<String> = getJson("/heating/profiles").getList("name")

    /** The dashboard shows a target only for an area with a heater. */
    private fun givenAreaWithHeater(): UUID {
        val area = anArea()
        areasRepository.save(area)
        val heaterId = randomGenerator.uuid()
        devicesRepository.create(
            heaterId,
            anActuatorProviderData(provider = Provider.NETATMO, model = DeviceModel("netatmo/Smarther"))
        ).shouldBeRight()
        actuatorsAssignmentsRepository.assign(area.uuid, heaterId).shouldBeRight()
        return area.uuid
    }

    private fun createProfile(name: String, defaultTemperature: String): UUID =
        given()
            .contentType(ContentType.JSON)
            .authenticated()
            .body("""{"name": "$name", "defaultTemperature": $defaultTemperature, "intervals": []}""")
            .`when`()
            .post("/heating/profiles")
            .then()
            .statusCode(201)
            .extract()
            .`as`(HeatingProfileResponse::class.java)
            .id

    private fun assignProfile(areaId: UUID, profileId: UUID) {
        given()
            .contentType(ContentType.JSON)
            .authenticated()
            .body("""{"profileId": "$profileId"}""")
            .`when`()
            .put("/areas/$areaId/heating-profile")
            .then()
            .statusCode(204)
    }

    private fun getJson(path: String): JsonPath =
        given().authenticated().`when`().get(path).then().statusCode(200).extract().body().jsonPath()

    private companion object {
        const val TARGET = "areas[0].measurements.heating.targetTemperature"
    }
}
