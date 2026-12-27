package org.agrfesta.sh.api.core.application.usecases.heating

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import io.mockk.verify
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingEvaluationRequester
import org.agrfesta.sh.api.core.application.ports.outbounds.home.HomeStateRefreshPublisher
import org.agrfesta.sh.api.core.domain.areas.AreaTemperatureSetting
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.failures.AreaNotFound
import org.agrfesta.sh.api.core.domain.failures.HeatingScheduleRepositoryError
import org.agrfesta.sh.api.core.domain.failures.OverlappingIntervals
import org.agrfesta.sh.api.core.domain.failures.ScheduleTemperatureOutOfRange
import org.agrfesta.sh.api.domain.aScheduleTemperature
import org.agrfesta.sh.api.domain.aTemperatureInterval
import org.agrfesta.sh.api.domain.anArea
import org.agrfesta.sh.api.utils.FakeAreasRepository
import org.agrfesta.sh.api.utils.FakeTemperatureSettingsRepository
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.LocalTime
import java.util.*

class ReplaceHeatingScheduleServiceTest {

    private val areasRepository = FakeAreasRepository()
    private val temperatureSettingsRepository = FakeTemperatureSettingsRepository(areasRepository)
    private val homeStateRefreshPublisher: HomeStateRefreshPublisher = mockk(relaxUnitFun = true)
    private val heatingEvaluationRequester: HeatingEvaluationRequester = mockk(relaxUnitFun = true)

    private val sut = ReplaceHeatingScheduleService(
        areasRepository,
        temperatureSettingsRepository,
        homeStateRefreshPublisher,
        heatingEvaluationRequester
    )

    @Test
    fun `execute() Returns OverlappingIntervals and stores no setting when intervals overlap`() {
        val areaId = UUID.randomUUID()
        areasRepository.givenArea(anArea(uuid = areaId))
        val overlapping = listOf(
            anIntervalOnEveryDay(LocalTime.of(8, 0), LocalTime.of(10, 0)),
            anIntervalOnEveryDay(LocalTime.of(9, 0), LocalTime.of(11, 0))
        )

        sut.execute(areaId, aScheduleTemperature(), overlapping)
            .shouldBeLeft()
            .shouldBe(OverlappingIntervals)

        withClue("overlapping intervals should store no setting") {
            temperatureSettingsRepository.storedSetting(areaId).shouldBeNull()
        }
    }

    @Test
    fun `execute() returns ScheduleTemperatureOutOfRange and keeps the previous setting for a default of 200`() {
        // Given
        val areaId = UUID.randomUUID()
        areasRepository.givenArea(anArea(uuid = areaId))
        val previous = AreaTemperatureSetting(areaId, Temperature.of("18"), emptySet())
        temperatureSettingsRepository.givenSetting(previous)
        val outOfRange = Temperature.of("200")

        // When
        val result = sut.execute(areaId, outOfRange, emptyList())

        // Then
        result.shouldBeLeft() shouldBe ScheduleTemperatureOutOfRange(outOfRange)
        withClue("the rejected schedule should leave the previous setting unchanged") {
            temperatureSettingsRepository.storedSetting(areaId) shouldBe previous
        }
    }

    @Test
    fun `execute() returns ScheduleTemperatureOutOfRange for a default of 200 even when intervals overlap`() {
        // Given
        val areaId = UUID.randomUUID()
        areasRepository.givenArea(anArea(uuid = areaId))
        val outOfRange = Temperature.of("200")
        val overlapping = listOf(
            anIntervalOnEveryDay(LocalTime.of(8, 0), LocalTime.of(10, 0)),
            anIntervalOnEveryDay(LocalTime.of(9, 0), LocalTime.of(11, 0))
        )

        // When
        val result = sut.execute(areaId, outOfRange, overlapping)

        // Then
        withClue("the temperature should be reported before the overlap") {
            result.shouldBeLeft() shouldBe ScheduleTemperatureOutOfRange(outOfRange)
        }
    }

    @Test
    fun `execute() returns ScheduleTemperatureOutOfRange for a default of 200 even when the area does not exist`() {
        // Given
        val missingAreaId = UUID.randomUUID()
        val outOfRange = Temperature.of("200")

        // When
        val result = sut.execute(missingAreaId, outOfRange, emptyList())

        // Then
        withClue("the temperature should be reported before the missing area") {
            result.shouldBeLeft() shouldBe ScheduleTemperatureOutOfRange(outOfRange)
        }
    }

    @Test
    fun `execute() Returns AreaNotFound when area does not exist`() {
        val areaId = UUID.randomUUID()
        temperatureSettingsRepository.givenWriteFails()

        withClue("a missing area should be reported without writing the setting, whose write fails") {
            sut.execute(areaId, aScheduleTemperature(), emptyList())
                .shouldBeLeft()
                .shouldBe(AreaNotFound(areaId))
        }
    }

    @Test
    fun `execute() Returns HeatingScheduleRepositoryError when createSetting fails`() {
        val areaId = UUID.randomUUID()
        areasRepository.givenArea(anArea(uuid = areaId))
        temperatureSettingsRepository.givenWriteFails()

        sut.execute(areaId, aScheduleTemperature(), emptyList())
            .shouldBeLeft()
            .shouldBe(HeatingScheduleRepositoryError)
    }

    @Test
    fun `execute() Returns HeatingScheduleView with correct data on success`() {
        val areaId = UUID.randomUUID()
        val defaultTemperature = aScheduleTemperature()
        val interval1 = anIntervalOnEveryDay(LocalTime.of(8, 0), LocalTime.of(10, 0))
        val interval2 = anIntervalOnEveryDay(LocalTime.of(12, 0), LocalTime.of(14, 0))
        areasRepository.givenArea(anArea(uuid = areaId))

        val result = sut.execute(areaId, defaultTemperature, listOf(interval1, interval2)).shouldBeRight()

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

        withClue("the stored setting should hold the default temperature and the intervals of the request") {
            temperatureSettingsRepository.storedSetting(areaId) shouldBe
                AreaTemperatureSetting(areaId, defaultTemperature, setOf(interval1, interval2))
        }
    }

    @Test
    fun `execute() returns intervals sorted by startTime ascending regardless of input order`() {
        // Given
        val areaId = UUID.randomUUID()
        val noon = anIntervalOnEveryDay(LocalTime.of(12, 0), LocalTime.of(14, 0))
        val morning = anIntervalOnEveryDay(LocalTime.of(8, 0), LocalTime.of(10, 0))
        val evening = anIntervalOnEveryDay(LocalTime.of(18, 0), LocalTime.of(20, 0))
        areasRepository.givenArea(anArea(uuid = areaId))

        // When
        val result = sut.execute(areaId, aScheduleTemperature(), listOf(noon, morning, evening)).shouldBeRight()

        // Then
        withClue("intervals should be sorted by startTime ascending") {
            result.intervals.map { it.startTime } shouldBe listOf(
                morning.startTime, noon.startTime, evening.startTime
            )
        }
    }

    @Test
    fun `execute() publishes home state refresh after a successful save`() {
        val areaId = UUID.randomUUID()
        areasRepository.givenArea(anArea(uuid = areaId))

        sut.execute(areaId, aScheduleTemperature(), emptyList())

        verify { homeStateRefreshPublisher.publish() }
    }

    @Test
    fun `execute() does not publish home state refresh when the save fails`() {
        val areaId = UUID.randomUUID()
        areasRepository.givenArea(anArea(uuid = areaId))
        temperatureSettingsRepository.givenWriteFails()

        sut.execute(areaId, aScheduleTemperature(), emptyList())

        verify(exactly = 0) { homeStateRefreshPublisher.publish() }
    }

    @Test
    fun `execute() requests a heating evaluation after a successful save`() {
        // Given
        val areaId = UUID.randomUUID()
        areasRepository.givenArea(anArea(uuid = areaId))

        // When
        sut.execute(areaId, aScheduleTemperature(), emptyList())

        // Then
        verify(exactly = 1) { heatingEvaluationRequester.request() }
    }

    @Test
    fun `execute() requests no heating evaluation when the save fails`() {
        // Given
        val areaId = UUID.randomUUID()
        areasRepository.givenArea(anArea(uuid = areaId))
        temperatureSettingsRepository.givenWriteFails()

        // When
        val result = sut.execute(areaId, aScheduleTemperature(), emptyList())

        // Then
        result.shouldBeLeft().shouldBe(HeatingScheduleRepositoryError)
        verify(exactly = 0) { heatingEvaluationRequester.request() }
    }

    @Test
    fun `execute() Returns HeatingScheduleView with empty intervals when no intervals provided`() {
        val areaId = UUID.randomUUID()
        val defaultTemperature = aScheduleTemperature()
        areasRepository.givenArea(anArea(uuid = areaId))

        val result = sut.execute(areaId, defaultTemperature, emptyList()).shouldBeRight()

        result.defaultTemperature shouldBe defaultTemperature
        result.intervals shouldHaveSize 0
    }

    private fun anIntervalOnEveryDay(start: LocalTime, end: LocalTime) =
        aTemperatureInterval(startTime = start, endTime = end, days = DayOfWeek.entries.toSet())
}
