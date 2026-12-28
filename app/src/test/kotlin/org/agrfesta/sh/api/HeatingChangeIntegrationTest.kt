package org.agrfesta.sh.api

import com.fasterxml.jackson.databind.ObjectMapper
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.ktor.http.HttpStatusCode
import io.mockk.coEvery
import io.restassured.RestAssured.given
import io.restassured.http.ContentType
import kotlinx.coroutines.runBlocking
import org.agrfesta.sh.api.controllers.HeatingProfileResponse
import org.agrfesta.sh.api.controllers.HeatingScheduleResponse
import org.agrfesta.sh.api.controllers.authenticated
import org.agrfesta.sh.api.core.application.ports.outbounds.Cache
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.ActuatorsAssignmentsRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.SensorsAssignmentsRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.DevicesRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.settings.TemperatureSettingsRepository
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.devices.DeviceModel
import org.agrfesta.sh.api.core.domain.devices.Provider
import org.agrfesta.sh.api.domain.aSensorProviderData
import org.agrfesta.sh.api.domain.anActuatorProviderData
import org.agrfesta.sh.api.domain.anArea
import org.agrfesta.sh.api.domain.anAreaTemperatureSetting
import org.agrfesta.sh.api.persistence.jdbc.repositories.PropertyJdbcRepository
import org.agrfesta.sh.api.providers.netatmo.NetatmoClientAsserter
import org.agrfesta.sh.api.providers.netatmo.NetatmoService.Companion.NETATMO_ACCESS_TOKEN_CACHE_KEY
import org.agrfesta.sh.api.providers.netatmo.aNetatmoHomeStatus
import org.agrfesta.test.mothers.aJsonNode
import org.agrfesta.test.mothers.aRandomUniqueString
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.util.UUID
import kotlin.time.Duration.Companion.seconds

/** A change that affects heating starts an evaluation. The Smarther ON command sets the room setpoint to 30°. */
class HeatingChangeIntegrationTest(
    private val areasRepository: AreasRepository,
    private val devicesRepository: DevicesRepository,
    private val sensorsAssignmentsRepository: SensorsAssignmentsRepository,
    private val actuatorsAssignmentsRepository: ActuatorsAssignmentsRepository,
    private val temperatureSettingsRepository: TemperatureSettingsRepository,
    private val propertyRepository: PropertyJdbcRepository,
    private val netatmoClientAsserter: NetatmoClientAsserter,
    private val cache: Cache
) : AbstractIntegrationTest() {
    /** Builds the SwitchBot payloads: the provider ports exchange Jackson 2 JSON trees. */
    private val providerPayloadMapper = ObjectMapper()

    @BeforeEach
    fun setUpHeating() {
        netatmoClientAsserter.clear()
        cache.set(NETATMO_ACCESS_TOKEN_CACHE_KEY, aRandomUniqueString())
        netatmoClientAsserter.givenHomeStatusFetchResponse(aNetatmoHomeStatus())
        propertyRepository.upsert("heating.enabled", "true")
        propertyRepository.upsert("heating.strategy", "COMFORT")
    }

    @Test fun `replaceHeatingSchedule() turns the Smarther ON when the target rises from 19 to 22 degrees`() {
        // Given
        val areaId = givenAreaWithSmarther(current = "20.0", target = "19")
        netatmoClientAsserter.givenSetStatusResponse(aJsonNode())

        // When
        replaceTarget(areaId, "22")

        // Then
        assertOnIsSent()
    }

    @Test fun `replaceHeatingSchedule() returns 200 and saves the target when Netatmo answers 503 to the command`() {
        // Given
        val areaId = givenAreaWithSmarther(current = "20.0", target = "19")
        netatmoClientAsserter.givenSetStatusFailureFor(BigDecimal("30"), HttpStatusCode.ServiceUnavailable)

        // When
        replaceTarget(areaId, "22")

        // Then
        assertOnIsSent()
        val schedule = given()
            .authenticated()
            .`when`()
            .get("/areas/$areaId/heating-schedule")
            .then()
            .statusCode(200)
            .extract()
            .`as`(HeatingScheduleResponse::class.java)
        withClue("the new target should stay saved when the command to the heater fails") {
            schedule.defaultTemperature shouldBe Temperature.of("22").value
        }
    }

    @Test fun `assignHeatingProfile() turns the Smarther ON when the target rises from 19 to 22 degrees`() {
        // Given
        val areaId = givenAreaWithSmarther(current = "20.0", target = "19")
        netatmoClientAsserter.givenSetStatusResponse(aJsonNode())
        val warmProfileId = given()
            .contentType(ContentType.JSON)
            .authenticated()
            .body("""{"name": "Comfort", "defaultTemperature": 22, "intervals": []}""")
            .`when`()
            .post("/heating/profiles")
            .then()
            .statusCode(201)
            .extract()
            .`as`(HeatingProfileResponse::class.java)
            .id

        // When
        given()
            .contentType(ContentType.JSON)
            .authenticated()
            .body("""{"profileId": "$warmProfileId"}""")
            .`when`()
            .put("/areas/$areaId/heating-profile")
            .then()
            .statusCode(204)

        // Then
        assertOnIsSent()
    }

    private fun givenAreaWithSmarther(current: String, target: String): UUID {
        val area = anArea()
        areasRepository.save(area)
        temperatureSettingsRepository.createSetting(
            anAreaTemperatureSetting(areaId = area.uuid, defaultTemperature = Temperature.of(target))
        )
        val meterData = aSensorProviderData(model = DeviceModel("switchbot/Meter"))
        val meterId = randomGenerator.uuid()
        devicesRepository.create(meterId, meterData).shouldBeRight()
        sensorsAssignmentsRepository.assign(area.uuid, meterId).shouldBeRight()
        coEvery { switchBotDevicesClient.getDeviceStatus(meterData.deviceProviderId) } returns
            providerPayloadMapper.readTree("""{"body":{"temperature":$current,"humidity":50}}""")
        val smartherId = randomGenerator.uuid()
        devicesRepository.create(
            smartherId,
            anActuatorProviderData(provider = Provider.NETATMO, model = DeviceModel("netatmo/Smarther"))
        ).shouldBeRight()
        actuatorsAssignmentsRepository.assign(area.uuid, smartherId).shouldBeRight()
        return area.uuid
    }

    private fun replaceTarget(areaId: UUID, target: String) {
        given()
            .contentType(ContentType.JSON)
            .authenticated()
            .body("""{ "defaultTemperature": $target, "intervals": [] }""")
            .`when`()
            .put("/areas/$areaId/heating-schedule")
            .then()
            .statusCode(200)
    }

    private fun assertOnIsSent() = runBlocking {
        withClue("the Smarther should receive ON without waiting for the scheduled evaluation") {
            eventually(10.seconds) {
                netatmoClientAsserter.setPointTemperaturesSent() shouldBe
                    listOf(BigDecimal("30").stripTrailingZeros())
            }
        }
    }
}
