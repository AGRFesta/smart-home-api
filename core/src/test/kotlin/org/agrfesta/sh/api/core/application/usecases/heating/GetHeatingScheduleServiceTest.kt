package org.agrfesta.sh.api.core.application.usecases.heating

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.application.readmodels.areas.HeatingScheduleView
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.failures.AreaNotFound
import org.agrfesta.sh.api.core.domain.failures.HeatingScheduleRetrievalStorageFailure
import org.agrfesta.sh.api.domain.aHeatingProfile
import org.agrfesta.sh.api.domain.aTemperatureInterval
import org.agrfesta.sh.api.domain.anArea
import org.agrfesta.sh.api.utils.FakeAreaHeatingProfilesRepository
import org.agrfesta.sh.api.utils.FakeAreasRepository
import org.junit.jupiter.api.Test
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SUNDAY
import java.time.LocalTime
import java.util.UUID

class GetHeatingScheduleServiceTest {

    private val areasRepository = FakeAreasRepository()
    private val areaHeatingProfilesRepository = FakeAreaHeatingProfilesRepository(areasRepository)

    private val sut = GetHeatingScheduleService(
        areasRepository,
        AreaHeatingScheduleFinder(areaHeatingProfilesRepository)
    )

    @Test
    fun `execute() returns AreaNotFound when area does not exist`() {
        val areaId = UUID.randomUUID()
        areaHeatingProfilesRepository.givenReadFails()

        withClue("a missing area should be reported without reading its profile, whose read fails") {
            sut.execute(areaId)
                .shouldBeLeft()
                .shouldBe(AreaNotFound(areaId))
        }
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
    fun `execute() returns null when the area follows no profile`() {
        val areaId = UUID.randomUUID()
        areasRepository.givenArea(anArea(uuid = areaId))

        sut.execute(areaId).shouldBeRight().shouldBe(null)
    }

    @Test
    fun `execute() returns the schedule of the followed profile`() {
        // Given
        val areaId = UUID.randomUUID()
        areasRepository.givenArea(anArea(uuid = areaId))
        val mondayMorning = aTemperatureInterval(
            temperature = Temperature.of("21"),
            startTime = LocalTime.of(7, 0),
            endTime = LocalTime.of(9, 0),
            days = setOf(MONDAY)
        )
        val mondayEvening = aTemperatureInterval(
            temperature = Temperature.of("20"),
            startTime = LocalTime.of(18, 0),
            endTime = LocalTime.of(22, 0),
            days = setOf(MONDAY)
        )
        areaHeatingProfilesRepository.givenFollows(
            areaId,
            aHeatingProfile(
                name = "Lavoro",
                defaultTemperature = Temperature.of("18"),
                intervals = setOf(mondayMorning, mondayEvening)
            )
        )

        // When
        val result = sut.execute(areaId)

        // Then
        withClue("the schedule should be the one of the profile") {
            result.shouldBeRight() shouldBe
                HeatingScheduleView.from(Temperature.of("18"), listOf(mondayMorning, mondayEvening))
        }
    }

    @Test
    fun `execute() returns a schedule without intervals when the followed profile has none`() {
        // Given
        val areaId = UUID.randomUUID()
        areasRepository.givenArea(anArea(uuid = areaId))
        areaHeatingProfilesRepository.givenFollows(
            areaId,
            aHeatingProfile(defaultTemperature = Temperature.of("7"), intervals = emptySet())
        )

        // When
        val result = sut.execute(areaId)

        // Then
        withClue("the schedule should hold only the default temperature of the profile") {
            result.shouldBeRight() shouldBe HeatingScheduleView(Temperature.of("7"), emptyList())
        }
    }

    @Test
    fun `execute() returns the days of each interval in week order`() {
        // Given
        val areaId = UUID.randomUUID()
        val interval = aTemperatureInterval(days = linkedSetOf(FRIDAY, MONDAY))
        areasRepository.givenArea(anArea(uuid = areaId))
        areaHeatingProfilesRepository.givenFollows(areaId, aHeatingProfile(intervals = setOf(interval)))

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
        areaHeatingProfilesRepository.givenFollows(
            areaId,
            aHeatingProfile(intervals = linkedSetOf(sundayMorning, mondayEvening, mondayAndFridayMorning))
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
}
