package org.agrfesta.sh.api

import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.json.shouldEqualJson
import io.kotest.assertions.withClue
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.mockk.every
import io.restassured.RestAssured
import io.restassured.RestAssured.given
import io.restassured.http.ContentType
import io.restassured.path.json.JsonPath
import kotlinx.coroutines.runBlocking
import org.agrfesta.sh.api.controllers.HomeDashboardResponse
import org.agrfesta.sh.api.controllers.authenticated
import org.agrfesta.sh.api.core.application.ports.outbounds.Cache
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.ActuatorsAssignmentsRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.DevicesRepository
import org.agrfesta.sh.api.core.domain.devices.DeviceModel
import org.agrfesta.sh.api.core.domain.devices.Provider
import org.agrfesta.sh.api.core.domain.heating.SharedHeatingStrategy
import org.agrfesta.sh.api.core.domain.heating.SharedHeatingStrategy.COMFORT
import org.agrfesta.sh.api.core.domain.heating.SharedHeatingStrategy.ECONOMY
import org.agrfesta.sh.api.domain.anActuatorProviderData
import org.agrfesta.sh.api.domain.anArea
import org.agrfesta.sh.api.home.HomeStreamBroadcaster
import org.agrfesta.sh.api.persistence.jdbc.repositories.PropertyJdbcRepository
import org.agrfesta.sh.api.providers.netatmo.NetatmoClientAsserter
import org.agrfesta.sh.api.providers.netatmo.NetatmoService.Companion.NETATMO_ACCESS_TOKEN_CACHE_KEY
import org.agrfesta.test.mothers.aJsonNode
import org.agrfesta.test.mothers.aRandomUniqueString
import org.junit.jupiter.api.Test
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.io.IOException
import java.math.BigDecimal
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse.BodyHandlers
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

class HeatingIntegrationTest(
    private val propertyRepository: PropertyJdbcRepository,
    private val areasRepository: AreasRepository,
    private val devicesRepository: DevicesRepository,
    private val actuatorsAssignmentsRepository: ActuatorsAssignmentsRepository,
    private val netatmoClientAsserter: NetatmoClientAsserter,
    private val cache: Cache,
    private val homeStreamBroadcaster: HomeStreamBroadcaster
) : AbstractIntegrationTest() {

    // /// setHeatingEnabled ////////////////////////////////////////////////////////////////////////////////////////////

    @Test fun `setHeatingEnabled() enables heating, pushes a stream update and is reflected by GET home`() {
        // Given
        propertyRepository.upsert("heating.enabled", "false")

        // When / Then
        assertSwitchIsSavedPushedAndReflected(enabled = true)
    }

    @Test fun `setHeatingEnabled() disables heating, pushes a stream update and is reflected by GET home`() {
        // Given
        propertyRepository.upsert("heating.enabled", "true")

        // When / Then
        assertSwitchIsSavedPushedAndReflected(enabled = false)
    }

    @Test fun `setHeatingEnabled() turns off every registered Smarther, assigned to an area or not, when disabling`() {
        // Given
        netatmoClientAsserter.clear()
        cache.set(NETATMO_ACCESS_TOKEN_CACHE_KEY, aRandomUniqueString())
        netatmoClientAsserter.givenSetStatusResponse(aJsonNode(), times = 2)
        propertyRepository.upsert("heating.enabled", "true")
        val livingRoom = anArea()
        areasRepository.save(livingRoom)
        val assigned = randomGenerator.uuid()
        devicesRepository.create(assigned, aSmartherData()).shouldBeRight()
        actuatorsAssignmentsRepository.assign(livingRoom.uuid, assigned).shouldBeRight()
        devicesRepository.create(randomGenerator.uuid(), aSmartherData()).shouldBeRight()

        // When
        val responseBody = given()
            .authenticated()
            .contentType(ContentType.JSON)
            .body("""{ "enabled": false }""")
            .`when`()
            .put("/heating/enabled")
            .then()
            .statusCode(200)
            .extract().body().asString()

        // Then
        withClue("the response should report no failed heater") {
            responseBody shouldEqualJson """{ "enabled": false }"""
        }
        withClue("each Smarther should receive one OFF: the room setpoint at its minimum of 7") {
            runBlocking { netatmoClientAsserter.setPointTemperaturesSent() } shouldBe
                listOf(BigDecimal("7"), BigDecimal("7"))
        }
    }

    @Test fun `setHeatingEnabled() turns off the Smarther while the send to a stream client is blocked`() {
        // Given
        netatmoClientAsserter.clear()
        cache.set(NETATMO_ACCESS_TOKEN_CACHE_KEY, aRandomUniqueString())
        netatmoClientAsserter.givenSetStatusResponse(aJsonNode())
        propertyRepository.upsert("heating.enabled", "true")
        devicesRepository.create(randomGenerator.uuid(), aSmartherData()).shouldBeRight()
        val blockedClient = BlockedEmitter()
        every { sseEmitterFactory.create() } returns blockedClient
        homeStreamBroadcaster.register()

        try {
            // When
            given()
                .authenticated()
                .contentType(ContentType.JSON)
                .body("""{ "enabled": false }""")
                .`when`()
                .put("/heating/enabled")
                .then()
                .statusCode(200)

            // Then
            withClue("the Smarther should receive OFF: the room setpoint at its minimum of 7") {
                runBlocking { netatmoClientAsserter.setPointTemperaturesSent() } shouldBe listOf(BigDecimal("7"))
            }
            withClue("the stream update should reach the blocked client") {
                blockedClient.sendStarted.await(5, SECONDS) shouldBe true
            }
            withClue("the send should still be blocked after the response") {
                blockedClient.sendEnded.count shouldBe 1
            }
        } finally {
            blockedClient.release.countDown()
        }
    }

    // /// setHeatingStrategy ///////////////////////////////////////////////////////////////////////////////////////////

    @Test fun `setHeatingStrategy() sets COMFORT, pushes a stream update and is reflected by GET home`() {
        // Given
        propertyRepository.upsert("heating.strategy", "ECONOMY")

        // When / Then
        assertStrategyIsSavedPushedAndReflected(strategy = COMFORT)
    }

    @Test fun `setHeatingStrategy() sets ECONOMY, pushes a stream update and is reflected by GET home`() {
        // Given
        propertyRepository.upsert("heating.strategy", "COMFORT")

        // When / Then
        assertStrategyIsSavedPushedAndReflected(strategy = ECONOMY)
    }

    // //////////////////////////////////////////////////////////////////////////////////////////////////////////////////

    private fun assertSwitchIsSavedPushedAndReflected(enabled: Boolean) {
        assertHomeStreamUpdateAfter {
            given()
                .authenticated()
                .contentType(ContentType.JSON)
                .body("""{ "enabled": $enabled }""")
                .`when`()
                .put("/heating/enabled")
                .then()
                .statusCode(200)
        }

        withClue("heating.enabled should be saved in PostgreSQL") {
            propertyRepository.findEntry("heating.enabled").shouldNotBeNull().value shouldBe enabled.toString()
        }
        withClue("GET /home should report the saved flag as heatingActive") {
            getHome().getBoolean("globalState.heatingActive.value") shouldBe enabled
        }
    }

    private fun assertStrategyIsSavedPushedAndReflected(strategy: SharedHeatingStrategy) {
        assertHomeStreamUpdateAfter {
            given()
                .authenticated()
                .contentType(ContentType.JSON)
                .body("""{ "strategy": "${strategy.name}" }""")
                .`when`()
                .put("/heating/strategy")
                .then()
                .statusCode(200)
        }

        withClue("heating.strategy should be saved in PostgreSQL") {
            propertyRepository.findEntry("heating.strategy").shouldNotBeNull().value shouldBe strategy.name
        }
        withClue("GET /home should report the saved strategy") {
            getHome().getString("globalState.strategy.value") shouldBe strategy.name
        }
    }

    private fun assertHomeStreamUpdateAfter(request: () -> Unit) {
        val dataEvents = LinkedBlockingQueue<String>()
        val streamRequest = HttpRequest.newBuilder()
            .uri(URI.create("${RestAssured.baseURI}/home/stream"))
            .header("Authorization", "Bearer e88230d7d195479dabb1a6650343633f")
            .GET()
            .build()
        val reader = HttpClient.newHttpClient().send(streamRequest, BodyHandlers.ofInputStream())
            .body().bufferedReader()
        val readerThread = thread(isDaemon = true) {
            runCatching { reader.forEachLine { line -> if (line.startsWith("data:")) dataEvents.put(line) } }
        }

        try {
            dataEvents.poll(5, SECONDS).shouldNotBeNull()

            request()

            withClue("a stream client should receive an update after the value is saved") {
                dataEvents.poll(5, SECONDS).shouldNotBeNull() shouldContain "globalState"
            }
        } finally {
            readerThread.interrupt()
            reader.close()
        }
    }

    /**
     * A connected client that receives the initial dashboard, then stops reading. Once released, or after ten seconds,
     * the blocked send fails, so the broadcaster drops the client. It ignores the scheduled keep-alives, so
     * [sendStarted] reports a dashboard update only.
     */
    private class BlockedEmitter : SseEmitter() {
        val sendStarted = CountDownLatch(1)
        val sendEnded = CountDownLatch(1)
        val release = CountDownLatch(1)
        private val initialSent = AtomicBoolean(false)

        override fun send(builder: SseEventBuilder) {
            if (builder.build().none { it.data is HomeDashboardResponse }) return
            if (initialSent.compareAndSet(false, true)) return
            sendStarted.countDown()
            release.await(10, SECONDS)
            sendEnded.countDown()
            throw IOException("client gone")
        }
    }

    private fun aSmartherData() =
        anActuatorProviderData(provider = Provider.NETATMO, model = DeviceModel("netatmo/Smarther"))

    private fun getHome(): JsonPath = given()
        .authenticated()
        .`when`()
        .get("/home")
        .then()
        .statusCode(200)
        .extract().body().jsonPath()
}
