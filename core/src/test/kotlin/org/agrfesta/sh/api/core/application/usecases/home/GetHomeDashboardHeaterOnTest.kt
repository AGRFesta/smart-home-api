package org.agrfesta.sh.api.core.application.usecases.home

import arrow.core.right
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.agrfesta.sh.api.core.application.devices.DeviceModelCatalog
import org.agrfesta.sh.api.core.application.ports.outbounds.TimeProvider
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasWithDevicesRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.AirConditioner
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.Heater
import org.agrfesta.sh.api.core.application.readmodels.areas.AreaWithDevicesView
import org.agrfesta.sh.api.core.application.readmodels.commons.FieldFailure
import org.agrfesta.sh.api.core.application.readmodels.commons.FieldResult
import org.agrfesta.sh.api.core.application.readmodels.commons.FieldSuccess
import org.agrfesta.sh.api.core.application.readmodels.home.HomeDashboardView
import org.agrfesta.sh.api.core.application.usecases.heating.aScheduleFinderWithoutProfiles
import org.agrfesta.sh.api.core.domain.devices.DeviceModel
import org.agrfesta.sh.api.domain.aDevicePrototype
import org.agrfesta.sh.api.domain.aSensor
import org.agrfesta.sh.api.domain.anActuator
import org.agrfesta.sh.api.domain.anAreaWithDevicesView
import org.agrfesta.sh.api.utils.FakeAlertsRepository
import org.agrfesta.sh.api.utils.FakeAreasRepository
import org.agrfesta.sh.api.utils.FakeDevicesRepository
import org.agrfesta.sh.api.utils.FakeHeaterStatesRepository
import org.agrfesta.sh.api.utils.FakeHeatingSettingsRepository
import org.agrfesta.sh.api.utils.FakeSensorsCurrentReadingsRepository
import org.agrfesta.sh.api.utils.FakeTemperatureSettingsRepository
import org.agrfesta.test.mothers.aRandomUniqueString
import org.junit.jupiter.api.Test
import java.time.LocalDateTime
import java.util.UUID

/** Whether the dashboard shows the heating of an area as on. */
class GetHomeDashboardHeaterOnTest {
    private val areasWithDevicesRepository: AreasWithDevicesRepository = mockk()
    private val timeProvider: TimeProvider = mockk {
        every { currentLocalDateTime() } returns LocalDateTime.of(2026, 12, 7, 8, 0)
    }
    private val heaterStates = FakeHeaterStatesRepository(FakeDevicesRepository())
    private val heaterModel = DeviceModel(aRandomUniqueString())
    private val airConditionerModel = DeviceModel(aRandomUniqueString())
    private val unknownState = FieldFailure("Unable to determine whether the heating is on")

    private val sut = GetHomeDashboardService(
        FakeHeatingSettingsRepository(),
        areasWithDevicesRepository,
        FakeSensorsCurrentReadingsRepository(),
        aScheduleFinderWithoutProfiles(FakeTemperatureSettingsRepository(FakeAreasRepository())),
        timeProvider,
        FakeAlertsRepository(),
        DeviceModelCatalog(
            listOf(
                aDevicePrototype(model = heaterModel, driverType = Heater::class),
                aDevicePrototype(model = airConditionerModel, driverType = AirConditioner::class)
            )
        ),
        heaterStates
    )

    @Test fun `execute() area heaterOn is null when the area has only a sensor`() {
        // Given
        val area = anAreaWithDevicesView(sensors = listOf(aSensor()), actuators = emptyList())

        // When
        val heaterOn = heaterOnOf(area)

        // Then
        withClue("heaterOn should be null for an area without a heater") {
            heaterOn shouldBe FieldSuccess(null)
        }
    }

    @Test fun `execute() area heaterOn is a FieldFailure when the only heater was never commanded`() {
        // Given
        val area = anAreaWithDevicesView(actuators = listOf(aHeater()))

        // When
        val heaterOn = heaterOnOf(area)

        // Then
        withClue("heaterOn should be a failure, not false, when the state of the heater is unknown") {
            heaterOn shouldBe unknownState
        }
    }

    @Test fun `execute() area heaterOn is true when the stored state of its heater is on`() {
        // Given
        val heater = aHeater()
        heaterStates.givenState(heater.uuid, isOn = true)

        // When
        val heaterOn = heaterOnOf(anAreaWithDevicesView(actuators = listOf(heater)))

        // Then
        withClue("heaterOn should be true when the heater of the area is on") {
            heaterOn shouldBe FieldSuccess(true)
        }
    }

    @Test fun `execute() area heaterOn is false when the stored state of its heater is off`() {
        // Given
        val heater = aHeater()
        heaterStates.givenState(heater.uuid, isOn = false)

        // When
        val heaterOn = heaterOnOf(anAreaWithDevicesView(actuators = listOf(heater)))

        // Then
        withClue("heaterOn should be false when the heater of the area is off") {
            heaterOn shouldBe FieldSuccess(false)
        }
    }

    @Test fun `execute() area heaterOn is true when one of its heaters is off and another is on`() {
        // Given
        val off = aHeater()
        val on = aHeater()
        heaterStates.givenState(off.uuid, isOn = false)
        heaterStates.givenState(on.uuid, isOn = true)

        // When
        val heaterOn = heaterOnOf(anAreaWithDevicesView(actuators = listOf(off, on)))

        // Then
        withClue("heaterOn should be true when at least one heater of the area is on") {
            heaterOn shouldBe FieldSuccess(true)
        }
    }

    @Test
    fun `execute() area heaterOn is a FieldFailure when a heater is off and another was never commanded`() {
        // Given
        val off = aHeater()
        val neverCommanded = aHeater()
        heaterStates.givenState(off.uuid, isOn = false)

        // When
        val heaterOn = heaterOnOf(anAreaWithDevicesView(actuators = listOf(off, neverCommanded)))

        // Then
        withClue("heaterOn should be a failure when a heater that could be on has an unknown state") {
            heaterOn shouldBe unknownState
        }
    }

    @Test fun `execute() area heaterOn is false when all its heaters are off`() {
        // Given
        val first = aHeater()
        val second = aHeater()
        heaterStates.givenState(first.uuid, isOn = false)
        heaterStates.givenState(second.uuid, isOn = false)

        // When
        val heaterOn = heaterOnOf(anAreaWithDevicesView(actuators = listOf(first, second)))

        // Then
        withClue("heaterOn should be false when no heater of the area is on") {
            heaterOn shouldBe FieldSuccess(false)
        }
    }

    @Test fun `execute() area heaterOn is true when one of its heaters is on and another was never commanded`() {
        // Given
        val neverCommanded = aHeater()
        val on = aHeater()
        heaterStates.givenState(on.uuid, isOn = true)

        // When
        val heaterOn = heaterOnOf(anAreaWithDevicesView(actuators = listOf(neverCommanded, on)))

        // Then
        withClue("heaterOn should be true when one heater is on, whatever the state of the other") {
            heaterOn shouldBe FieldSuccess(true)
        }
    }

    @Test fun `execute() area heaterOn is null when its only actuator is not a heater`() {
        // Given
        val airConditioner = anActuator(model = airConditionerModel)

        // When
        val heaterOn = heaterOnOf(anAreaWithDevicesView(actuators = listOf(airConditioner)))

        // Then
        withClue("heaterOn should be null when the only actuator of the area is an air conditioner") {
            heaterOn shouldBe FieldSuccess(null)
        }
    }

    @Test fun `execute() area heaterOn ignores an actuator that is not a heater`() {
        // Given
        val airConditioner = anActuator(model = airConditionerModel)
        val off = aHeater()
        heaterStates.givenState(off.uuid, isOn = false)

        // When
        val heaterOn = heaterOnOf(anAreaWithDevicesView(actuators = listOf(airConditioner, off)))

        // Then
        withClue("heaterOn should be the state of the heater, not a failure caused by the air conditioner") {
            heaterOn shouldBe FieldSuccess(false)
        }
    }

    @Test fun `execute() area heaterOn is true for every area that shares a heater that is on`() {
        // Given
        val shared = aHeater()
        heaterStates.givenState(shared.uuid, isOn = true)
        val livingRoom = anAreaWithDevicesView(actuators = listOf(shared))
        val bedroom = anAreaWithDevicesView(actuators = listOf(shared))
        givenAreas(livingRoom, bedroom)

        // When
        val dashboard = sut.execute().shouldBeRight()

        // Then
        withClue("heaterOn should be true for both areas, whichever area required the heating") {
            dashboard.heaterOnByArea() shouldBe
                mapOf(livingRoom.uuid to FieldSuccess(true), bedroom.uuid to FieldSuccess(true))
        }
    }

    @Test
    fun `execute() area heaterOn is a FieldFailure only for areas with a heater when the states read fails`() {
        // Given
        val heated = anAreaWithDevicesView(actuators = listOf(aHeater()))
        val notHeated = anAreaWithDevicesView(sensors = listOf(aSensor()), actuators = emptyList())
        givenAreas(heated, notHeated)
        heaterStates.givenReadFails()

        // When
        val dashboard = sut.execute().shouldBeRight()

        // Then
        withClue("heaterOn should be a failure with a heater, and null without one") {
            dashboard.heaterOnByArea() shouldBe
                mapOf(heated.uuid to unknownState, notHeated.uuid to FieldSuccess(null))
        }
        withClue("the other fields of the dashboard should still be present") {
            dashboard.globalState.heatingActive shouldBe FieldSuccess(false)
        }
    }

    private fun aHeater() = anActuator(model = heaterModel)

    private fun givenAreas(vararg areas: AreaWithDevicesView) {
        every { areasWithDevicesRepository.getAllAreasWithDevices() } returns areas.toList().right()
    }

    /** The `heaterOn` that the dashboard shows for [area], the only area of the home. */
    private fun heaterOnOf(area: AreaWithDevicesView): FieldResult<Boolean?> {
        givenAreas(area)
        return sut.execute().shouldBeRight().heaterOnByArea().values.single()
    }

    private fun HomeDashboardView.heaterOnByArea(): Map<UUID, FieldResult<Boolean?>> =
        areas.associate { it.id to it.measurements.heating.shouldNotBeNull().heaterOn }
}
