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
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.Heater
import org.agrfesta.sh.api.core.application.readmodels.commons.FieldSuccess
import org.agrfesta.sh.api.core.application.usecases.heating.AreaHeatingScheduleFinder
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.devices.DeviceModel
import org.agrfesta.sh.api.domain.aDevicePrototype
import org.agrfesta.sh.api.domain.aHeatingProfile
import org.agrfesta.sh.api.domain.aTemperatureInterval
import org.agrfesta.sh.api.domain.anActuator
import org.agrfesta.sh.api.domain.anAreaWithDevicesView
import org.agrfesta.sh.api.utils.FakeAlertsRepository
import org.agrfesta.sh.api.utils.FakeAreaHeatingProfilesRepository
import org.agrfesta.sh.api.utils.FakeDevicesRepository
import org.agrfesta.sh.api.utils.FakeHeaterStatesRepository
import org.agrfesta.sh.api.utils.FakeHeatingSettingsRepository
import org.agrfesta.sh.api.utils.FakeSensorsCurrentReadingsRepository
import org.agrfesta.test.mothers.aRandomUniqueString
import org.junit.jupiter.api.Test
import java.time.DayOfWeek.MONDAY
import java.time.LocalDateTime
import java.time.LocalTime

/** The target temperature that the dashboard shows for an area that follows a heating profile. */
class GetHomeDashboardHeatingProfileTest {
    private val areaHeatingProfilesRepository = FakeAreaHeatingProfilesRepository()
    private val timeProvider: TimeProvider = mockk()
    private val heaterModel = DeviceModel(aRandomUniqueString())
    private val area = anAreaWithDevicesView(actuators = listOf(anActuator(model = heaterModel)))
    private val areasWithDevicesRepository: AreasWithDevicesRepository = mockk {
        every { getAllAreasWithDevices() } returns listOf(area).right()
    }
    private val mondayAtEight = LocalDateTime.of(2026, 12, 7, 8, 0)
    private val mondayAtTen = LocalDateTime.of(2026, 12, 7, 10, 0)

    private val sut = GetHomeDashboardService(
        FakeHeatingSettingsRepository(),
        areasWithDevicesRepository,
        FakeSensorsCurrentReadingsRepository(),
        AreaHeatingScheduleFinder(areaHeatingProfilesRepository),
        timeProvider,
        FakeAlertsRepository(),
        DeviceModelCatalog(listOf(aDevicePrototype(model = heaterModel, driverType = Heater::class))),
        FakeHeaterStatesRepository(FakeDevicesRepository())
    )

    @Test
    fun `execute() area heating targetTemperature follows the intervals of the profile`() {
        // Given
        val work = aHeatingProfile(
            name = "Lavoro",
            defaultTemperature = Temperature.of("18"),
            intervals = setOf(
                aTemperatureInterval(
                    temperature = Temperature.of("21"),
                    startTime = LocalTime.of(7, 0),
                    endTime = LocalTime.of(9, 0),
                    days = setOf(MONDAY)
                )
            )
        )
        areaHeatingProfilesRepository.givenFollows(area.uuid, work)
        every { timeProvider.currentLocalDateTime() } returnsMany listOf(mondayAtEight, mondayAtTen)

        // When
        val atEight = sut.execute().shouldBeRight()
        val atTen = sut.execute().shouldBeRight()

        // Then
        withClue("targetTemperature on monday 08:00 should be the one of the active interval") {
            atEight.areas.single().measurements.heating.shouldNotBeNull()
                .targetTemperature shouldBe FieldSuccess(Temperature.of("21"))
        }
        withClue("targetTemperature on monday 10:00 should be the default, no interval is active") {
            atTen.areas.single().measurements.heating.shouldNotBeNull()
                .targetTemperature shouldBe FieldSuccess(Temperature.of("18"))
        }
    }
}
