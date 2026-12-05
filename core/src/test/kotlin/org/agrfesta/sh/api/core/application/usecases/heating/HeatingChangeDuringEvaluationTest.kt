package org.agrfesta.sh.api.core.application.usecases.heating

import arrow.core.right
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.agrfesta.sh.api.core.application.ports.outbounds.TimeProvider
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasWithDevicesRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.ProviderDevicesFactory
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingEvaluationRequester
import org.agrfesta.sh.api.core.application.ports.outbounds.home.HomeStateRefreshPublisher
import org.agrfesta.sh.api.core.application.usecases.heating.EvaluateHeatingStateService.Companion.HEATING_ENABLED_KEY
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.devices.ActuatorStatus
import org.agrfesta.sh.api.core.domain.devices.Provider
import org.agrfesta.sh.api.core.domain.heating.decideComfort
import org.agrfesta.sh.api.domain.aSensor
import org.agrfesta.sh.api.domain.anActuator
import org.agrfesta.sh.api.domain.anArea
import org.agrfesta.sh.api.domain.anAreaTemperatureSetting
import org.agrfesta.sh.api.domain.anAreaWithDevicesView
import org.agrfesta.sh.api.utils.FakeAreasRepository
import org.agrfesta.sh.api.utils.FakeDevicesRepository
import org.agrfesta.sh.api.utils.FakePropertyRepository
import org.agrfesta.sh.api.utils.FakeTemperatureSettingsRepository
import org.agrfesta.test.mothers.aThermoHygroDataValue
import org.junit.jupiter.api.Test
import java.time.LocalDateTime
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS
import kotlin.concurrent.thread

/** A change made while a heating evaluation is in progress takes effect with the evaluation it requests. */
class HeatingChangeDuringEvaluationTest {
    private val propertyRepository = FakePropertyRepository()
    private val devicesRepository = FakeDevicesRepository()
    private val factory: ProviderDevicesFactory = mockk {
        every { provider } returns Provider.SWITCHBOT
    }
    private val areasRepository = FakeAreasRepository()
    private val areasWithDevicesRepository: AreasWithDevicesRepository = mockk()
    private val temperatureSettingsRepository = FakeTemperatureSettingsRepository(areasRepository)
    private val strategySelector: HeatingStrategySelector = mockk {
        every { select() } returns ::decideComfort
    }
    private val timeProvider: TimeProvider = mockk {
        every { currentLocalDateTime() } returns LocalDateTime.of(2026, 12, 7, 12, 0)
    }
    private val homeStateRefreshPublisher: HomeStateRefreshPublisher = mockk(relaxUnitFun = true)

    private val evaluation = EvaluateHeatingStateService(
        RegisteredDeviceDrivers(devicesRepository, listOf(factory)),
        areasWithDevicesRepository,
        temperatureSettingsRepository,
        strategySelector,
        propertyRepository,
        timeProvider,
        HeatingActuationLock()
    )
    private lateinit var requestedEvaluation: Thread
    private val requester = object : HeatingEvaluationRequester {
        override fun request() {
            requestedEvaluation = thread { evaluation.execute() }
        }
    }
    private val replaceSchedule = ReplaceHeatingScheduleService(
        areasRepository,
        temperatureSettingsRepository,
        homeStateRefreshPublisher,
        requester
    )

    @Test fun `a target raised while an evaluation sends OFF leaves the heater ON`() {
        // Given
        propertyRepository.givenProperty(HEATING_ENABLED_KEY, "true")
        val areaId = UUID.randomUUID()
        val heater = givenHeaterInArea(areaId, current = Temperature.of("20"))
        temperatureSettingsRepository.givenSetting(
            anAreaTemperatureSetting(areaId = areaId, defaultTemperature = Temperature.of("19"))
        )
        val offInFlight = CountDownLatch(1)
        val releaseOff = CountDownLatch(1)
        heater.beforeOff = {
            offInFlight.countDown()
            releaseOff.await(5, SECONDS)
        }
        val evaluationInProgress = thread { evaluation.execute() }
        offInFlight.await(5, SECONDS) shouldBe true

        // When
        replaceSchedule.execute(areaId, Temperature.of("22"), emptyList()).shouldBeRight()
        requestedEvaluation.join(500)
        releaseOff.countDown()
        evaluationInProgress.join(5_000)
        requestedEvaluation.join(5_000)

        // Then
        withClue("the requested evaluation should follow the one in progress and read the target of 22°") {
            heater.commands shouldBe listOf(HeaterCommandSent.OFF, HeaterCommandSent.ON)
        }
    }

    private fun givenHeaterInArea(areaId: UUID, current: Temperature): FakeHeater {
        areasRepository.givenArea(anArea(uuid = areaId))
        val sensorDto = aSensor()
        val sensor = sensorDto.toSensorMockk(factory)
        every { sensor.fetchReadings() } returns aThermoHygroDataValue(temperature = current).right()
        val heater = FakeHeater(status = ActuatorStatus.OFF)
        val heaterDto = anActuator(uuid = heater.uuid)
        every { factory.createDevice(heaterDto) } returns heater
        devicesRepository.givenDevice(sensorDto, heaterDto)
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns
            listOf(
                anAreaWithDevicesView(uuid = areaId, sensors = listOf(sensorDto), actuators = listOf(heaterDto))
            ).right()
        return heater
    }
}
