package org.agrfesta.sh.api

import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.restassured.RestAssured
import io.restassured.RestAssured.given
import io.restassured.path.json.JsonPath
import org.agrfesta.sh.api.controllers.authenticated
import org.agrfesta.sh.api.core.application.ports.inbounds.heating.EvaluateHeatingStateUseCase
import org.agrfesta.sh.api.core.application.ports.outbounds.Cache
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.ActuatorsAssignmentsRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.DevicesRepository
import org.agrfesta.sh.api.core.domain.devices.DeviceModel
import org.agrfesta.sh.api.core.domain.devices.Provider
import org.agrfesta.sh.api.domain.anActuatorProviderData
import org.agrfesta.sh.api.domain.anArea
import org.agrfesta.sh.api.persistence.jdbc.repositories.HeaterStatesJdbcRepository
import org.agrfesta.sh.api.persistence.jdbc.repositories.PropertyJdbcRepository
import org.agrfesta.sh.api.providers.netatmo.NetatmoClientAsserter
import org.agrfesta.sh.api.providers.netatmo.NetatmoService.Companion.NETATMO_ACCESS_TOKEN_CACHE_KEY
import org.agrfesta.test.mothers.aJsonNode
import org.agrfesta.test.mothers.aRandomUniqueString
import org.junit.jupiter.api.Test
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse.BodyHandlers
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit.SECONDS
import kotlin.concurrent.thread

/** Whether the heating of an area is on, from the command of a Smarther to the clients of the dashboard. */
class AreaHeaterOnIntegrationTest(
    private val evaluateHeatingState: EvaluateHeatingStateUseCase,
    private val areasRepository: AreasRepository,
    private val devicesRepository: DevicesRepository,
    private val actuatorsAssignmentsRepository: ActuatorsAssignmentsRepository,
    private val heaterStatesRepository: HeaterStatesJdbcRepository,
    private val propertyRepository: PropertyJdbcRepository,
    private val netatmoClientAsserter: NetatmoClientAsserter,
    private val cache: Cache
) : AbstractIntegrationTest() {

    @Test fun `getHomeStream() pushes heaterOn false after a heating evaluation turns the Smarther off`() {
        // Given
        netatmoClientAsserter.clear()
        cache.set(NETATMO_ACCESS_TOKEN_CACHE_KEY, aRandomUniqueString())
        netatmoClientAsserter.givenSetStatusResponse(aJsonNode())
        propertyRepository.upsert("heating.enabled", "true")
        // Without a sensor the area cannot be heated, so the evaluation sends OFF.
        heaterStatesRepository.save(anAreaWithASmarther(), isOn = true)

        withHomeStream { dashboards ->
            withClue("the initial event should show the heating of the area as on") {
                dashboards.nextHeaterOn() shouldBe true
            }

            // When
            evaluateHeatingState.execute().shouldBeRight()

            // Then
            withClue("the client should receive heaterOn false without waiting for the next sensor readings") {
                dashboards.nextHeaterOn() shouldBe false
            }
        }
    }

    @Test fun `getHome() returns heaterOn from the state stored in PostgreSQL, without a heating evaluation`() {
        // Given
        heaterStatesRepository.save(anAreaWithASmarther(), isOn = true)

        // When
        val home = given()
            .authenticated()
            .`when`()
            .get("/home")
            .then()
            .statusCode(200)
            .extract().body().jsonPath()

        // Then
        withClue("heaterOn should be the stored state") {
            home.heaterOn() shouldBe true
        }
    }

    /** One area whose only device is a Smarther; returns the id of the Smarther. */
    private fun anAreaWithASmarther(): UUID {
        val livingRoom = anArea()
        areasRepository.save(livingRoom)
        val smarther = randomGenerator.uuid()
        devicesRepository.create(
            smarther,
            anActuatorProviderData(provider = Provider.NETATMO, model = DeviceModel("netatmo/Smarther"))
        ).shouldBeRight()
        actuatorsAssignmentsRepository.assign(livingRoom.uuid, smarther).shouldBeRight()
        return smarther
    }

    private fun JsonPath.heaterOn(): Boolean? = get("areas[0].measurements.heating.heaterOn.value")

    /** Waits for the next dashboard pushed to the client. */
    private fun LinkedBlockingQueue<String>.nextHeaterOn(): Boolean? =
        JsonPath(poll(5, SECONDS).shouldNotBeNull().removePrefix("data:")).heaterOn()

    private fun withHomeStream(block: (LinkedBlockingQueue<String>) -> Unit) {
        val dataEvents = LinkedBlockingQueue<String>()
        val request = HttpRequest.newBuilder()
            .uri(URI.create("${RestAssured.baseURI}/home/stream"))
            .header("Authorization", "Bearer e88230d7d195479dabb1a6650343633f")
            .GET()
            .build()
        val reader = HttpClient.newHttpClient().send(request, BodyHandlers.ofInputStream()).body().bufferedReader()
        val readerThread = thread(isDaemon = true) {
            runCatching { reader.forEachLine { line -> if (line.startsWith("data:")) dataEvents.put(line) } }
        }
        try {
            block(dataEvents)
        } finally {
            readerThread.interrupt()
            reader.close()
        }
    }
}
