package org.agrfesta.sh.api.core.application.usecases.heating

import arrow.core.left
import arrow.core.right
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.agrfesta.sh.api.core.application.ports.outbounds.TimeProvider
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasWithDevicesRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.FailureByException
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.ProviderDevicesFactory
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.Sensor
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.SharedHeater
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingSettingsRepository
import org.agrfesta.sh.api.core.application.readmodels.areas.AreaWithDevicesView
import org.agrfesta.sh.api.core.domain.areas.AreaTemperatureSetting
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.devices.ActuatorStatus
import org.agrfesta.sh.api.core.domain.devices.Device
import org.agrfesta.sh.api.core.domain.devices.Provider
import org.agrfesta.sh.api.core.domain.failures.ActuatorFailureByException
import org.agrfesta.sh.api.core.domain.failures.ActuatorOperationFailure
import org.agrfesta.sh.api.core.domain.failures.AreaRepositoryError
import org.agrfesta.sh.api.core.domain.failures.AreasUnavailable
import org.agrfesta.sh.api.core.domain.failures.DevicesUnavailable
import org.agrfesta.sh.api.core.domain.failures.HeatingFlagUnavailable
import org.agrfesta.sh.api.core.domain.heating.ActuationOutcome
import org.agrfesta.sh.api.core.domain.heating.HeaterActionOutcome
import org.agrfesta.sh.api.core.domain.heating.HeaterCommand
import org.agrfesta.sh.api.core.domain.heating.HeatingEvaluationReport
import org.agrfesta.sh.api.domain.aSensor
import org.agrfesta.sh.api.domain.anActuator
import org.agrfesta.sh.api.domain.anAreaWithDevicesView
import org.agrfesta.sh.api.utils.FakeAreasRepository
import org.agrfesta.sh.api.utils.FakeDevicesRepository
import org.agrfesta.sh.api.utils.FakeHeatingSettingsRepository
import org.agrfesta.sh.api.utils.FakeTemperatureSettingsRepository
import org.agrfesta.test.mothers.aThermoHygroDataValue
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

class EvaluateHeatingStateServiceTest {

    private val devicesRepository = FakeDevicesRepository()
    private val factory: ProviderDevicesFactory = mockk {
        every { provider } returns Provider.SWITCHBOT
    }
    private val areasWithDevicesRepository: AreasWithDevicesRepository = mockk()
    private val temperatureSettingsRepository = FakeTemperatureSettingsRepository(FakeAreasRepository())
    private val heatingSettings = FakeHeatingSettingsRepository()
    private val timeProvider: TimeProvider = mockk()

    private val sut = anEvaluation()

    init {
        every { timeProvider.currentLocalDateTime() } returns LocalDateTime.now()
        heatingSettings.givenEnabled(true)
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns emptyList<AreaWithDevicesView>().right()
    }

    @Test
    fun `execute() returns Skipped and does not act when heating is disabled`() {
        // Given
        heatingSettings.givenEnabled(false)
        devicesRepository.givenReadFails()

        // When
        val result = sut.execute()

        // Then
        withClue("a disabled heating should not read the devices, whose read fails") {
            result shouldBe HeatingEvaluationReport.Skipped.right()
        }
        verify(exactly = 0) { areasWithDevicesRepository.getAllAreasWithDevices() }
    }

    @Test
    fun `execute() returns HeatingFlagUnavailable and does not act when the enabled-flag fetch fails`() {
        // Given
        heatingSettings.givenReadFails()
        devicesRepository.givenReadFails()

        // When
        val result = sut.execute()

        // Then
        withClue("an unreadable heating flag must surface as a failure, before the devices are read") {
            result shouldBe HeatingFlagUnavailable.left()
        }
        verify(exactly = 0) { areasWithDevicesRepository.getAllAreasWithDevices() }
    }

    @Test
    fun `execute() returns Skipped and does not act when the heating flag was never written`() {
        // Given
        devicesRepository.givenReadFails()

        // When
        val result = anEvaluation(heatingSettings = FakeHeatingSettingsRepository()).execute()

        // Then
        withClue("a missing heating flag means heating is disabled: no failure, and no read of the devices") {
            result shouldBe HeatingEvaluationReport.Skipped.right()
        }
        verify(exactly = 0) { areasWithDevicesRepository.getAllAreasWithDevices() }
    }

    @Test
    fun `execute() returns DevicesUnavailable and does not act when device fetch fails`() {
        // Given
        devicesRepository.givenReadFails()

        // When
        val result = sut.execute()

        // Then
        withClue("a failed device fetch must surface as a failure, not as a silent skip") {
            result shouldBe DevicesUnavailable.left()
        }
        verify(exactly = 0) { areasWithDevicesRepository.getAllAreasWithDevices() }
    }

    @Test
    fun `execute() returns AreasUnavailable and commands no heater when area fetch fails`() {
        // Given
        val (heaterDto, heater) = aStubbedHeater()
        devicesRepository.givenDevice(heaterDto)
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns AreaRepositoryError.left()

        // When
        val result = sut.execute()

        // Then
        withClue("a failed area fetch must surface as a failure, not as a silent skip") {
            result shouldBe AreasUnavailable.left()
        }
        withClue("without the areas, a registered heater should not be taken for one that serves no area") {
            verify(exactly = 0) { heater.on() }
            verify(exactly = 0) { heater.off() }
        }
    }

    @Test
    fun `execute() returns Evaluated with no outcomes when there are no heatable areas`() {
        // Given — area with a resolved sensor but no heater: not heatable
        val sensorDto = aSensor()
        sensorDto.toSensorMockk(factory)
        val areaDto = anAreaWithDevicesView(sensors = listOf(sensorDto), actuators = emptyList())
        devicesRepository.givenDevice(sensorDto)
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(areaDto).right()

        // When
        val result = sut.execute()

        // Then
        withClue("no heatable areas is a successful evaluation with an empty report, not a failure") {
            result shouldBe HeatingEvaluationReport.Evaluated(emptyList()).right()
        }
    }

    @Test
    fun `execute() commands no heater when area actuator is missing from device registry`() {
        // Given — actuator referenced in area DTO but absent from device registry: only the sensor
        //         resolves, no heater → not heatable
        val sensorDto = aSensor()
        sensorDto.toSensorMockk(factory)
        val actuatorDto = anActuator()
        val areaDto = anAreaWithDevicesView(sensors = listOf(sensorDto), actuators = listOf(actuatorDto))
        devicesRepository.givenDevice(sensorDto) // actuatorDto absent from registry
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(areaDto).right()

        // When
        val result = sut.execute()

        // Then
        withClue("an actuator without a registered device should be left out of the report") {
            result shouldBe HeatingEvaluationReport.Evaluated(emptyList()).right()
        }
    }

    @Test
    fun `execute() turns OFF the heater of an area whose sensors are missing from the device registry`() {
        // Given — sensor referenced in area DTO but absent from device registry: no sensor resolves,
        //         area has no resolved sensors → not heatable
        val sensorDto = aSensor()
        val (heaterDto, heater) = aStubbedHeater()
        val areaDto = anAreaWithDevicesView(sensors = listOf(sensorDto), actuators = listOf(heaterDto))
        devicesRepository.givenDevice(heaterDto) // sensorDto absent from registry
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(areaDto).right()

        // When
        sut.execute()

        // Then
        withClue("a heater whose only area has no resolvable sensor should receive OFF") {
            verify(exactly = 1) { heater.off() }
        }
    }

    @Test
    fun `execute() turns OFF a heater whose only area has no sensor`() {
        // Given — the sensor left the area: the area is no longer heatable, its heater is still registered
        val (heaterDto, heater) = aStubbedHeater()
        val areaDto = anAreaWithDevicesView(sensors = emptyList(), actuators = listOf(heaterDto))
        devicesRepository.givenDevice(heaterDto)
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns listOf(areaDto).right()

        // When
        val result = sut.execute()

        // Then
        withClue("a heater with no heatable area should receive OFF, so it does not stay on") {
            result shouldBe HeatingEvaluationReport.Evaluated(
                listOf(HeaterActionOutcome(heater.uuid, HeaterCommand.OFF, ActuationOutcome.Issued))
            ).right()
            verify(exactly = 1) { heater.off() }
        }
    }

    @Test
    fun `execute() turns OFF a registered heater assigned to no area`() {
        // Given
        val (heaterDto, heater) = aStubbedHeater()
        devicesRepository.givenDevice(heaterDto)

        // When
        val result = sut.execute()

        // Then
        withClue("a registered heater outside every area should receive OFF, so it does not stay on") {
            result shouldBe HeatingEvaluationReport.Evaluated(
                listOf(HeaterActionOutcome(heater.uuid, HeaterCommand.OFF, ActuationOutcome.Issued))
            ).right()
            verify(exactly = 1) { heater.off() }
        }
    }

    @Test
    fun `execute() turns the heater ON when its area requires heating`() {
        // Given
        val heater = givenHeaterOfAnAreaThatRequiresHeating()

        // When
        val result = sut.execute()

        // Then
        withClue("a successful actuation must be reported per heater with the issued command") {
            result shouldBe HeatingEvaluationReport.Evaluated(
                listOf(HeaterActionOutcome(heater.uuid, HeaterCommand.ON, ActuationOutcome.Issued))
            ).right()
        }
        verify(exactly = 1) { heater.on() }
        verify(exactly = 0) { heater.off() }
    }

    @Test
    fun `execute() turns the heater OFF when its area does not require heating`() {
        // Given
        val heater = givenHeaterOfAnAreaAboveItsTarget()

        // When
        val result = sut.execute()

        // Then
        withClue("a successful actuation must be reported per heater with the issued command") {
            result shouldBe HeatingEvaluationReport.Evaluated(
                listOf(HeaterActionOutcome(heater.uuid, HeaterCommand.OFF, ActuationOutcome.Issued))
            ).right()
        }
        verify(exactly = 1) { heater.off() }
        verify(exactly = 0) { heater.on() }
    }

    @Test
    fun `execute() reports Failed with the actuation cause when the heater actuation fails`() {
        // Given
        val heater = givenHeaterOfAnAreaThatRequiresHeating()
        val failure = object : ActuatorOperationFailure {}
        every { heater.on() } returns failure.left()

        // When
        val result = sut.execute()

        // Then
        withClue("a failed actuation is a partial outcome in the report, carrying its cause") {
            result shouldBe HeatingEvaluationReport.Evaluated(
                listOf(HeaterActionOutcome(heater.uuid, HeaterCommand.ON, ActuationOutcome.Failed(failure)))
            ).right()
        }
    }

    @Test
    fun `execute() reports Failed with the actuation cause when the heater OFF actuation fails`() {
        // Given
        val heater = givenHeaterOfAnAreaAboveItsTarget()
        val failure = object : ActuatorOperationFailure {}
        every { heater.off() } returns failure.left()

        // When
        val result = sut.execute()

        // Then
        withClue("a failed OFF actuation must be reported as Failed with its cause, exactly like a failed ON") {
            result shouldBe HeatingEvaluationReport.Evaluated(
                listOf(HeaterActionOutcome(heater.uuid, HeaterCommand.OFF, ActuationOutcome.Failed(failure)))
            ).right()
        }
    }

    @Test
    fun `execute() keeps each heater in its status when its area is within 1 degree of the target`() {
        // Given
        val (onHeaterDto, onHeater) = aStubbedHeater(ActuatorStatus.ON)
        val (offHeaterDto, offHeater) = aStubbedHeater(ActuatorStatus.OFF)
        givenAreas(
            anAreaServedBy(
                listOf(onHeaterDto, offHeaterDto),
                current = Temperature.of("20.5"),
                target = Temperature.of("20")
            )
        )

        // When
        sut.execute()

        // Then
        withClue("the decision should read the status of each heater: the one that is ON stays ON") {
            verify(exactly = 1) { onHeater.on() }
            verify(exactly = 0) { onHeater.off() }
        }
        withClue("the decision should read the status of each heater: the one that is OFF stays OFF") {
            verify(exactly = 1) { offHeater.off() }
            verify(exactly = 0) { offHeater.on() }
        }
    }

    @Test
    fun `execute() decides with an UNDEFINED heater status when the status fetch fails`() {
        // Given
        val (belowHeaterDto, belowHeater) = aStubbedHeater()
        val (aboveHeaterDto, aboveHeater) = aStubbedHeater()
        val failure = object : ActuatorOperationFailure {}
        every { belowHeater.getActuatorStatus() } returns failure.left()
        every { aboveHeater.getActuatorStatus() } returns failure.left()
        givenAreasWithin1DegreeOfTheirTarget(belowHeaterDto, aboveHeaterDto)

        // When
        sut.execute()

        // Then
        withClue("with an UNDEFINED status, only the heater of the area below its target should be ON") {
            verify(exactly = 1) { belowHeater.on() }
            verify(exactly = 1) { aboveHeater.off() }
        }
    }

    @Test
    fun `execute() decides with an UNDEFINED heater status when the status fetch of the heater throws`() {
        // Given
        val (belowHeaterDto, belowHeater) = aStubbedHeater()
        val (aboveHeaterDto, aboveHeater) = aStubbedHeater()
        val exception = IllegalStateException("driver broke the port contract")
        every { belowHeater.getActuatorStatus() } throws exception
        every { aboveHeater.getActuatorStatus() } throws exception
        givenAreasWithin1DegreeOfTheirTarget(belowHeaterDto, aboveHeaterDto)

        // When
        sut.execute()

        // Then
        withClue("a status fetch that throws should degrade to UNDEFINED, as a failed fetch does") {
            verify(exactly = 1) { belowHeater.on() }
            verify(exactly = 1) { aboveHeater.off() }
        }
    }

    @Test
    fun `execute() averages sensor readings and ignores failing fetches in the area temperature`() {
        // Given — three sensors in one area: 10, failing, 20 -> average over the two successful readings is 15
        val (onHeaterDto, onHeater) = aStubbedHeater(ActuatorStatus.ON)
        val (offHeaterDto, offHeater) = aStubbedHeater(ActuatorStatus.OFF)
        givenAreas(
            anAreaServedBy(
                listOf(onHeaterDto, offHeaterDto),
                sensorDtos = listOf(
                    aStubbedSensor { every { fetchReadings() } returns aReadingOf("10") },
                    aStubbedSensor {
                        every { fetchReadings() } returns FailureByException(RuntimeException("unavailable")).left()
                    },
                    aStubbedSensor { every { fetchReadings() } returns aReadingOf("20") }
                ),
                target = Temperature.of("15")
            )
        )

        // When
        sut.execute()

        // Then
        withClue("an average of 15 is within 1 degree of the target of 15, so each heater should keep its status") {
            verify(exactly = 1) { onHeater.on() }
            verify(exactly = 1) { offHeater.off() }
        }
    }

    @Test
    fun `execute() leaves out of the area temperature the reading of a sensor whose fetch throws`() {
        // Given — two sensors in one area: 10 and throwing -> the area temperature is 10
        val (onHeaterDto, onHeater) = aStubbedHeater(ActuatorStatus.ON)
        val (offHeaterDto, offHeater) = aStubbedHeater(ActuatorStatus.OFF)
        givenAreas(
            anAreaServedBy(
                listOf(onHeaterDto, offHeaterDto),
                sensorDtos = listOf(
                    aStubbedSensor { every { fetchReadings() } returns aReadingOf("10") },
                    aStubbedSensor {
                        every { fetchReadings() } throws IllegalStateException("driver broke the port contract")
                    }
                ),
                target = Temperature.of("10")
            )
        )

        // When
        sut.execute()

        // Then
        withClue("the area should be at 10, within 1 degree of the target of 10: each heater keeps its status") {
            verify(exactly = 1) { onHeater.on() }
            verify(exactly = 1) { offHeater.off() }
        }
    }

    @Test
    fun `execute() turns the heater OFF when all sensor fetches of its area fail`() {
        // Given
        val (heaterDto, heater) = aStubbedHeater(ActuatorStatus.ON)
        val unavailableSensor = aStubbedSensor {
            every { fetchReadings() } returns FailureByException(RuntimeException("unavailable")).left()
        }
        givenAreas(anAreaServedBy(listOf(heaterDto), listOf(unavailableSensor), target = Temperature.of("21")))

        // When
        val result = sut.execute()

        // Then
        withClue("an area with an unknown temperature does not require heating, and is not an error") {
            result shouldBe HeatingEvaluationReport.Evaluated(
                listOf(HeaterActionOutcome(heater.uuid, HeaterCommand.OFF, ActuationOutcome.Issued))
            ).right()
        }
    }

    @Test
    fun `execute() applies a single command to a heater shared by multiple areas`() {
        // Given
        val (heaterDto, heater) = aStubbedHeater()
        givenAreas(
            anAreaServedBy(listOf(heaterDto), current = Temperature.of("18"), target = Temperature.of("21")),
            anAreaServedBy(listOf(heaterDto), current = Temperature.of("17"), target = Temperature.of("20"))
        )

        // When
        sut.execute()

        // Then
        withClue("areas sharing one heater form a single group -> one decision, one command") {
            verify(exactly = 1) { heater.on() }
            verify(exactly = 0) { heater.off() }
        }
    }

    @Test
    fun `execute() commands each heater by its own area when areas use different heaters`() {
        // Given
        val (heater1Dto, heater1) = aStubbedHeater()
        val (heater2Dto, heater2) = aStubbedHeater()
        givenAreas(
            anAreaServedBy(listOf(heater1Dto), current = Temperature.of("18"), target = Temperature.of("21")),
            anAreaServedBy(listOf(heater2Dto), current = Temperature.of("25"), target = Temperature.of("21"))
        )

        // When
        sut.execute()

        // Then
        withClue("distinct heaters form distinct groups -> one decision and one command per heater") {
            verify(exactly = 1) { heater1.on() }
            verify(exactly = 0) { heater1.off() }
            verify(exactly = 1) { heater2.off() }
            verify(exactly = 0) { heater2.on() }
        }
    }

    @Test
    fun `execute() turns the shared heater ON when only one of its areas requires heating`() {
        // Given — one area below its range, one in-band with the heater OFF, one above its range
        val (heaterDto, heater) = aStubbedHeater()
        givenAreas(
            anAreaServedBy(listOf(heaterDto), current = Temperature.of("20.5"), target = Temperature.of("20")),
            anAreaServedBy(listOf(heaterDto), current = Temperature.of("15"), target = Temperature.of("20")),
            anAreaServedBy(listOf(heaterDto), current = Temperature.of("25"), target = Temperature.of("20"))
        )

        // When
        sut.execute()

        // Then
        withClue("one area that requires heating should be enough, even when another is above its target") {
            verify(exactly = 1) { heater.on() }
            verify(exactly = 0) { heater.off() }
        }
    }

    @Test
    fun `execute() turns ON every heater of an area that requires heating`() {
        // Given — the living room, at 18° with target 21°, is served by two heaters
        val (heater1Dto, heater1) = aStubbedHeater()
        val (heater2Dto, heater2) = aStubbedHeater()
        givenAreas(
            anAreaServedBy(
                listOf(heater1Dto, heater2Dto),
                current = Temperature.of("18"),
                target = Temperature.of("21")
            )
        )

        // When
        val result = sut.execute()

        // Then
        withClue("each heater of an area should receive its own command: both heaters ON") {
            val heaters = result.shouldBeRight().shouldBeInstanceOf<HeatingEvaluationReport.Evaluated>().heaters
            heaters shouldContainExactlyInAnyOrder listOf(
                HeaterActionOutcome(heater1.uuid, HeaterCommand.ON, ActuationOutcome.Issued),
                HeaterActionOutcome(heater2.uuid, HeaterCommand.ON, ActuationOutcome.Issued)
            )
            verify(exactly = 1) { heater1.on() }
            verify(exactly = 1) { heater2.on() }
        }
    }

    @Test
    fun `execute() turns OFF the other heaters without areas when one OFF fails`() {
        // Given
        val (heater1Dto, heater1) = aStubbedHeater()
        val (heater2Dto, heater2) = aStubbedHeater()
        val failure = object : ActuatorOperationFailure {}
        every { heater1.off() } returns failure.left()
        devicesRepository.givenDevice(heater1Dto, heater2Dto)

        // When
        val result = sut.execute()

        // Then
        withClue("a failed OFF should be reported and should not stop the OFF of the other heater") {
            val heaters = result.shouldBeRight().shouldBeInstanceOf<HeatingEvaluationReport.Evaluated>().heaters
            heaters shouldContainExactlyInAnyOrder listOf(
                HeaterActionOutcome(heater1.uuid, HeaterCommand.OFF, ActuationOutcome.Failed(failure)),
                HeaterActionOutcome(heater2.uuid, HeaterCommand.OFF, ActuationOutcome.Issued)
            )
        }
    }

    @Test
    fun `execute() turns ON a heater of a heatable area when the OFF of a heater without areas fails`() {
        // Given
        val heater1 = givenHeaterOfAnAreaThatRequiresHeating()
        val heater2 = givenHeaterWithoutAreas()
        val failure = object : ActuatorOperationFailure {}
        every { heater2.off() } returns failure.left()

        // When
        val result = sut.execute()

        // Then
        withClue("a failed OFF should be reported and should not stop the ON of the other heater") {
            val heaters = result.shouldBeRight().shouldBeInstanceOf<HeatingEvaluationReport.Evaluated>().heaters
            heaters shouldContainExactlyInAnyOrder listOf(
                HeaterActionOutcome(heater1.uuid, HeaterCommand.ON, ActuationOutcome.Issued),
                HeaterActionOutcome(heater2.uuid, HeaterCommand.OFF, ActuationOutcome.Failed(failure))
            )
        }
    }

    @Test
    fun `execute() turns OFF a heater without areas when the ON of a heater of a heatable area fails`() {
        // Given
        val heater1 = givenHeaterOfAnAreaThatRequiresHeating()
        val heater2 = givenHeaterWithoutAreas()
        val failure = object : ActuatorOperationFailure {}
        every { heater1.on() } returns failure.left()

        // When
        val result = sut.execute()

        // Then
        withClue("a failed ON should be reported and should not stop the OFF of the other heater") {
            val heaters = result.shouldBeRight().shouldBeInstanceOf<HeatingEvaluationReport.Evaluated>().heaters
            heaters shouldContainExactlyInAnyOrder listOf(
                HeaterActionOutcome(heater1.uuid, HeaterCommand.ON, ActuationOutcome.Failed(failure)),
                HeaterActionOutcome(heater2.uuid, HeaterCommand.OFF, ActuationOutcome.Issued)
            )
        }
    }

    @Test
    fun `execute() reports a failed OFF and turns ON the other heater when the OFF of a heater without areas throws`() {
        // Given
        val heater1 = givenHeaterOfAnAreaThatRequiresHeating()
        val heater2 = givenHeaterWithoutAreas()
        val exception = IllegalStateException("driver broke the port contract")
        every { heater2.off() } throws exception

        // When
        val result = sut.execute()

        // Then
        withClue("an OFF that throws should be reported as failed and should not stop the ON of the other heater") {
            val heaters = result.shouldBeRight().shouldBeInstanceOf<HeatingEvaluationReport.Evaluated>().heaters
            heaters shouldContainExactlyInAnyOrder listOf(
                HeaterActionOutcome(heater1.uuid, HeaterCommand.ON, ActuationOutcome.Issued),
                HeaterActionOutcome(
                    heater2.uuid,
                    HeaterCommand.OFF,
                    ActuationOutcome.Failed(ActuatorFailureByException(exception))
                )
            )
        }
    }

    @Test
    fun `execute() reports a failed ON when the ON of a heater throws`() {
        // Given
        val heater = givenHeaterOfAnAreaThatRequiresHeating()
        val exception = IllegalStateException("driver broke the port contract")
        every { heater.on() } throws exception

        // When
        val result = sut.execute()

        // Then
        withClue("an ON that throws should be reported as a failed ON, carrying the exception") {
            result shouldBe HeatingEvaluationReport.Evaluated(
                listOf(
                    HeaterActionOutcome(
                        heater.uuid,
                        HeaterCommand.ON,
                        ActuationOutcome.Failed(ActuatorFailureByException(exception))
                    )
                )
            ).right()
        }
    }

    @Test
    fun `execute() reports a failed OFF when the OFF decided for a heater throws`() {
        // Given
        val heater = givenHeaterOfAnAreaAboveItsTarget()
        val exception = IllegalStateException("driver broke the port contract")
        every { heater.off() } throws exception

        // When
        val result = sut.execute()

        // Then
        withClue("an OFF decided for the areas of a heater that throws should be reported as a failed OFF") {
            result shouldBe HeatingEvaluationReport.Evaluated(
                listOf(
                    HeaterActionOutcome(
                        heater.uuid,
                        HeaterCommand.OFF,
                        ActuationOutcome.Failed(ActuatorFailureByException(exception))
                    )
                )
            ).right()
        }
    }

    private fun anEvaluation(heatingSettings: HeatingSettingsRepository = this.heatingSettings) =
        EvaluateHeatingStateService(
            RegisteredDeviceDrivers(devicesRepository, listOf(factory)),
            areasWithDevicesRepository,
            aScheduleFinderWithoutProfiles(temperatureSettingsRepository),
            heatingSettings,
            timeProvider,
            HeatingActuationLock(),
            aHeaterCommander(devicesRepository)
        )

    private fun givenHeaterOfAnAreaThatRequiresHeating(): SharedHeater {
        val (heaterDto, heater) = aStubbedHeater()
        givenAreas(anAreaServedBy(listOf(heaterDto), current = Temperature.of("18"), target = Temperature.of("21")))
        return heater
    }

    private fun givenHeaterOfAnAreaAboveItsTarget(): SharedHeater {
        val (heaterDto, heater) = aStubbedHeater()
        givenAreas(anAreaServedBy(listOf(heaterDto), current = Temperature.of("25"), target = Temperature.of("21")))
        return heater
    }

    private fun givenHeaterWithoutAreas(): SharedHeater {
        val (heaterDto, heater) = aStubbedHeater()
        devicesRepository.givenDevice(heaterDto)
        return heater
    }

    /**
     * Two areas whose command depends on the heater status: the one of [belowHeaterDto] is half a degree below
     * its target, the one of [aboveHeaterDto] half a degree above.
     */
    private fun givenAreasWithin1DegreeOfTheirTarget(belowHeaterDto: Device, aboveHeaterDto: Device) = givenAreas(
        anAreaServedBy(listOf(belowHeaterDto), current = Temperature.of("19.5"), target = Temperature.of("20")),
        anAreaServedBy(listOf(aboveHeaterDto), current = Temperature.of("20.5"), target = Temperature.of("20"))
    )

    /** Makes [areas] the only areas of the home, and registers their devices. */
    private fun givenAreas(vararg areas: AreaWithDevicesView) {
        areas.flatMap { it.sensors + it.actuators }.forEach { devicesRepository.givenDevice(it) }
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns areas.toList().right()
    }

    /** One area with a single sensor reading [current] and a [target] setting, served by [heaterDtos]. */
    private fun anAreaServedBy(heaterDtos: List<Device>, current: Temperature, target: Temperature) = anAreaServedBy(
        heaterDtos,
        listOf(
            aStubbedSensor { every { fetchReadings() } returns aThermoHygroDataValue(temperature = current).right() }
        ),
        target
    )

    private fun anAreaServedBy(
        heaterDtos: List<Device>,
        sensorDtos: List<Device>,
        target: Temperature
    ): AreaWithDevicesView {
        val areaDto = anAreaWithDevicesView(sensors = sensorDtos, actuators = heaterDtos)
        temperatureSettingsRepository.givenSetting(AreaTemperatureSetting(areaDto.uuid, target, emptySet()))
        return areaDto
    }

    private fun aStubbedSensor(stub: Sensor.() -> Unit): Device {
        val sensorDto = aSensor()
        sensorDto.toSensorMockk(factory).stub()
        return sensorDto
    }

    private fun aReadingOf(temperature: String) =
        aThermoHygroDataValue(temperature = Temperature.of(temperature)).right()

    private fun aStubbedHeater(status: ActuatorStatus = ActuatorStatus.OFF): Pair<Device, SharedHeater> {
        val actuatorDto = anActuator()
        val heater = actuatorDto.toSharedHeaterMockk(factory)
        every { heater.getActuatorStatus() } returns status.right()
        return actuatorDto to heater
    }
}
