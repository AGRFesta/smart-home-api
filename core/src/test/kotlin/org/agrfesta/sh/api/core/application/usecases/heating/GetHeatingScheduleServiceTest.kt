package org.agrfesta.sh.api.core.application.usecases.heating

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.application.readmodels.areas.HeatingScheduleView
import org.agrfesta.sh.api.core.domain.areas.AreaTemperatureSetting
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.failures.AreaNotFound
import org.agrfesta.sh.api.core.domain.failures.HeatingScheduleRetrievalStorageFailure
import org.agrfesta.sh.api.domain.aHeatingProfile
import org.agrfesta.sh.api.domain.aScheduleTemperature
import org.agrfesta.sh.api.domain.aTemperatureInterval
import org.agrfesta.sh.api.domain.anArea
import org.agrfesta.sh.api.domain.anAreaTemperatureSetting
import org.agrfesta.sh.api.utils.FakeAreaHeatingProfilesRepository
import org.agrfesta.sh.api.utils.FakeAreasRepository
import org.agrfesta.sh.api.utils.FakeHeatingProfilesRepository
import org.agrfesta.sh.api.utils.FakeTemperatureSettingsRepository
import org.junit.jupiter.api.Test
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SUNDAY
import java.time.LocalTime
import java.util.*

class GetHeatingScheduleServiceTest {

    private val areasRepository = FakeAreasRepository()
    private val temperatureSettingsRepository = FakeTemperatureSettingsRepository(areasRepository)
    private val heatingProfilesRepository = FakeHeatingProfilesRepository()
    private val areaHeatingProfilesRepository =
        FakeAreaHeatingProfilesRepository(areasRepository, heatingProfilesRepository)

    private val sut = GetHeatingScheduleService(
        areasRepository,
        AreaHeatingScheduleFinder(areaHeatingProfilesRepository, temperatureSettingsRepository)
    )

    @Test
    fun `execute() returns AreaNotFound when area does not exist`() {
        val areaId = UUID.randomUUID()
        temperatureSettingsRepository.givenReadFails()

        withClue("a missing area should be reported without reading the setting, whose read fails") {
            sut.execute(areaId)
                .shouldBeLeft()
                .shouldBe(AreaNotFound(areaId))
        }
    }

    @Test
    fun `execute() returns HeatingScheduleRetrievalStorageFailure when findAreaSetting fails`() {
        val areaId = UUID.randomUUID()
        areasRepository.givenArea(anArea(uuid = areaId))
        temperatureSettingsRepository.givenReadFails()

        sut.execute(areaId)
            .shouldBeLeft()
            .shouldBe(HeatingScheduleRetrievalStorageFailure)
    }

    @Test
    fun `execute() returns HeatingScheduleRetrievalStorageFailure when the followed profile lookup fails`() {
        // Given
        val areaId = UUID.randomUUID()
        areasRepository.givenArea(anArea(uuid = areaId))
        areaHeatingProfilesRepository.givenReadFails()

        // When
        val result = sut.execute(areaId)

        // Then
        result.shouldBeLeft() shouldBe HeatingScheduleRetrievalStorageFailure
    }

    @Test
    fun `execute() returns HeatingScheduleRetrievalStorageFailure when area fetch fails with AreaRepositoryError`() {
        val areaId = UUID.randomUUID()
        areasRepository.givenArea(anArea(uuid = areaId))
        areasRepository.givenReadFails()

        withClue("a failed area fetch should become the retrieval storage failure of the use case") {
            sut.execute(areaId)
                .shouldBeLeft()
                .shouldBe(HeatingScheduleRetrievalStorageFailure)
        }
    }

    @Test
    fun `execute() returns null when area exists but has no schedule`() {
        val areaId = UUID.randomUUID()
        areasRepository.givenArea(anArea(uuid = areaId))

        sut.execute(areaId).shouldBeRight().shouldBe(null)
    }

    @Test
    fun `execute() returns HeatingScheduleView with correct data when schedule exists`() {
        val areaId = UUID.randomUUID()
        val defaultTemperature = aScheduleTemperature()
        val interval1 = aTemperatureInterval(startTime = LocalTime.of(8, 0), endTime = LocalTime.of(10, 0))
        val interval2 = aTemperatureInterval(startTime = LocalTime.of(12, 0), endTime = LocalTime.of(14, 0))
        areasRepository.givenArea(anArea(uuid = areaId))
        temperatureSettingsRepository.givenSetting(
            AreaTemperatureSetting(
                areaId = areaId,
                defaultTemperature = defaultTemperature,
                temperatureSchedule = linkedSetOf(interval1, interval2)
            )
        )

        val result = sut.execute(areaId).shouldBeRight()!!

        result.defaultTemperature shouldBe defaultTemperature
        result.intervals shouldHaveSize 2

        val dto1 = result.intervals[0]
        dto1.temperature shouldBe interval1.temperature
        dto1.startTime shouldBe interval1.startTime
        dto1.endTime shouldBe interval1.endTime

        val dto2 = result.intervals[1]
        dto2.temperature shouldBe interval2.temperature
        dto2.startTime shouldBe interval2.startTime
        dto2.endTime shouldBe interval2.endTime
    }

    @Test
    fun `execute() returns the schedule of the followed profile, not the own schedule`() {
        // Given
        val areaId = UUID.randomUUID()
        areasRepository.givenArea(anArea(uuid = areaId))
        temperatureSettingsRepository.givenSetting(
            anAreaTemperatureSetting(areaId = areaId, defaultTemperature = Temperature.of("20"))
        )
        val mondayMorning = aTemperatureInterval(
            temperature = Temperature.of("21"),
            startTime = LocalTime.of(7, 0),
            endTime = LocalTime.of(9, 0),
            days = setOf(MONDAY)
        )
        val work = aHeatingProfile(
            name = "Lavoro",
            defaultTemperature = Temperature.of("18"),
            intervals = setOf(mondayMorning)
        )
        heatingProfilesRepository.givenProfile(work)
        areaHeatingProfilesRepository.givenFollows(areaId, work.uuid)

        // When
        val result = sut.execute(areaId)

        // Then
        withClue("the schedule should be the one of the profile") {
            result.shouldBeRight() shouldBe HeatingScheduleView.from(Temperature.of("18"), listOf(mondayMorning))
        }
    }

    @Test
    fun `execute() returns the days of each interval in week order`() {
        // Given
        val areaId = UUID.randomUUID()
        val interval = aTemperatureInterval(days = linkedSetOf(FRIDAY, MONDAY))
        areasRepository.givenArea(anArea(uuid = areaId))
        temperatureSettingsRepository.givenSetting(
            AreaTemperatureSetting(areaId, aScheduleTemperature(), setOf(interval))
        )

        // When
        val result = sut.execute(areaId).shouldBeRight()!!

        // Then
        withClue("the interval should carry its days, monday first") {
            result.intervals.single().days shouldBe listOf(MONDAY, FRIDAY)
        }
    }

    @Test
    fun `execute() returns intervals sorted by first day then by startTime regardless of repository order`() {
        // Given
        val areaId = UUID.randomUUID()
        val sundayMorning = aTemperatureInterval(
            startTime = LocalTime.of(6, 0),
            endTime = LocalTime.of(7, 0),
            days = setOf(SUNDAY)
        )
        val mondayEvening = aTemperatureInterval(
            startTime = LocalTime.of(22, 0),
            endTime = LocalTime.of(23, 0),
            days = setOf(MONDAY)
        )
        val mondayAndFridayMorning = aTemperatureInterval(
            startTime = LocalTime.of(7, 0),
            endTime = LocalTime.of(9, 0),
            days = setOf(MONDAY, FRIDAY)
        )
        areasRepository.givenArea(anArea(uuid = areaId))
        temperatureSettingsRepository.givenSetting(
            AreaTemperatureSetting(
                areaId = areaId,
                defaultTemperature = aScheduleTemperature(),
                temperatureSchedule = linkedSetOf(sundayMorning, mondayEvening, mondayAndFridayMorning)
            )
        )

        // When
        val result = sut.execute(areaId).shouldBeRight()!!

        // Then
        withClue("intervals should be sorted by their first day, then by startTime") {
            result.intervals.map { it.startTime } shouldBe listOf(
                mondayAndFridayMorning.startTime, mondayEvening.startTime, sundayMorning.startTime
            )
        }
    }

    @Test
    fun `execute() returns HeatingScheduleView with empty intervals when schedule has no intervals`() {
        val areaId = UUID.randomUUID()
        val defaultTemperature = aScheduleTemperature()
        areasRepository.givenArea(anArea(uuid = areaId))
        temperatureSettingsRepository.givenSetting(
            AreaTemperatureSetting(
                areaId = areaId,
                defaultTemperature = defaultTemperature,
                temperatureSchedule = emptySet()
            )
        )

        val result = sut.execute(areaId).shouldBeRight()!!

        result.defaultTemperature shouldBe defaultTemperature
        result.intervals shouldHaveSize 0
    }
}
