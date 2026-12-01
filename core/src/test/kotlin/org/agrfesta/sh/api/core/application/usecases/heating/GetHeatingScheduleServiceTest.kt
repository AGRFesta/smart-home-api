package org.agrfesta.sh.api.core.application.usecases.heating

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.domain.areas.AreaTemperatureSetting
import org.agrfesta.sh.api.core.domain.areas.TemperatureInterval
import org.agrfesta.sh.api.core.domain.failures.AreaNotFound
import org.agrfesta.sh.api.core.domain.failures.HeatingScheduleRepositoryError
import org.agrfesta.sh.api.domain.anArea
import org.agrfesta.sh.api.utils.FakeAreasRepository
import org.agrfesta.sh.api.utils.FakeTemperatureSettingsRepository
import org.agrfesta.test.mothers.aRandomTemperature
import org.junit.jupiter.api.Test
import java.time.LocalTime
import java.util.*

class GetHeatingScheduleServiceTest {

    private val areasRepository = FakeAreasRepository()
    private val temperatureSettingsRepository = FakeTemperatureSettingsRepository(areasRepository)

    private val sut = GetHeatingScheduleService(areasRepository, temperatureSettingsRepository)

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
    fun `execute() returns HeatingScheduleRepositoryError when findAreaSetting fails`() {
        val areaId = UUID.randomUUID()
        areasRepository.givenArea(anArea(uuid = areaId))
        temperatureSettingsRepository.givenReadFails()

        sut.execute(areaId)
            .shouldBeLeft()
            .shouldBe(HeatingScheduleRepositoryError)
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
        val defaultTemperature = aRandomTemperature()
        val interval1 = TemperatureInterval(aRandomTemperature(), LocalTime.of(8, 0), LocalTime.of(10, 0))
        val interval2 = TemperatureInterval(aRandomTemperature(), LocalTime.of(12, 0), LocalTime.of(14, 0))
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
    fun `execute() returns intervals sorted by startTime ascending regardless of repository order`() {
        // Given
        val areaId = UUID.randomUUID()
        val noon = TemperatureInterval(aRandomTemperature(), LocalTime.of(12, 0), LocalTime.of(14, 0))
        val morning = TemperatureInterval(aRandomTemperature(), LocalTime.of(8, 0), LocalTime.of(10, 0))
        val evening = TemperatureInterval(aRandomTemperature(), LocalTime.of(18, 0), LocalTime.of(20, 0))
        areasRepository.givenArea(anArea(uuid = areaId))
        temperatureSettingsRepository.givenSetting(
            AreaTemperatureSetting(
                areaId = areaId,
                defaultTemperature = aRandomTemperature(),
                temperatureSchedule = linkedSetOf(noon, morning, evening)
            )
        )

        // When
        val result = sut.execute(areaId).shouldBeRight()!!

        // Then
        withClue("intervals should be sorted by startTime ascending") {
            result.intervals.map { it.startTime } shouldBe listOf(
                morning.startTime, noon.startTime, evening.startTime
            )
        }
    }

    @Test
    fun `execute() returns HeatingScheduleView with empty intervals when schedule has no intervals`() {
        val areaId = UUID.randomUUID()
        val defaultTemperature = aRandomTemperature()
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
