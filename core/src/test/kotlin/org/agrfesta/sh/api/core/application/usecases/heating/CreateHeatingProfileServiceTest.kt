package org.agrfesta.sh.api.core.application.usecases.heating

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.agrfesta.sh.api.core.application.ports.outbounds.RandomGenerator
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileNameConflict
import org.agrfesta.sh.api.core.domain.failures.OverlappingIntervals
import org.agrfesta.sh.api.core.domain.failures.ScheduleTemperatureOutOfRange
import org.agrfesta.sh.api.core.domain.heating.HeatingProfile
import org.agrfesta.sh.api.core.domain.heating.HeatingProfileName
import org.agrfesta.sh.api.domain.aHeatingProfile
import org.agrfesta.sh.api.domain.aScheduleTemperature
import org.agrfesta.sh.api.domain.aTemperatureInterval
import org.agrfesta.sh.api.utils.FakeHeatingProfilesRepository
import org.junit.jupiter.api.Test
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.LocalTime
import java.util.UUID

class CreateHeatingProfileServiceTest {

    private val profilesRepository = FakeHeatingProfilesRepository()
    private val profileId = UUID.randomUUID()
    private val randomGenerator: RandomGenerator = mockk { every { uuid() } returns profileId }

    private val sut = CreateHeatingProfileService(profilesRepository, randomGenerator)

    @Test
    fun `execute() stores the profile and returns it with its id and its intervals in week order`() {
        // Given
        val name = HeatingProfileName.of("Lavoro")
        val defaultTemperature = Temperature.of("19")
        val saturday = aTemperatureInterval(
            startTime = LocalTime.of(8, 0),
            endTime = LocalTime.of(23, 0),
            days = setOf(SATURDAY)
        )
        val monday = aTemperatureInterval(
            startTime = LocalTime.of(18, 0),
            endTime = LocalTime.of(22, 0),
            days = setOf(MONDAY)
        )

        // When
        val view = sut.execute(name, defaultTemperature, listOf(saturday, monday)).shouldBeRight()

        // Then
        withClue("the repository should hold the profile under the generated id") {
            profilesRepository.storedProfiles() shouldContainExactly
                listOf(HeatingProfile(profileId, name, defaultTemperature, setOf(saturday, monday)))
        }
        withClue("the returned profile should have the generated id, the name and the default temperature") {
            view.uuid shouldBe profileId
            view.name shouldBe name
            view.schedule.defaultTemperature shouldBe defaultTemperature
        }
        withClue("the returned intervals should be in week order") {
            view.schedule.intervals.map { it.temperature to it.days } shouldContainExactly
                listOf(monday.temperature to listOf(MONDAY), saturday.temperature to listOf(SATURDAY))
        }
    }

    @Test
    fun `execute() returns ScheduleTemperatureOutOfRange and stores no profile for a default of 200`() {
        // Given
        val outOfRange = Temperature.of("200")

        // When
        val result = sut.execute(HeatingProfileName.of("Sbagliato"), outOfRange, emptyList())

        // Then
        result.shouldBeLeft() shouldBe ScheduleTemperatureOutOfRange(outOfRange)
        withClue("a rejected profile should not be stored") {
            profilesRepository.storedProfiles().shouldBeEmpty()
        }
    }

    @Test
    fun `execute() returns ScheduleTemperatureOutOfRange for a default of 200 even when intervals overlap`() {
        // Given
        val outOfRange = Temperature.of("200")
        val overlapping = listOf(
            aTemperatureInterval(startTime = LocalTime.of(8, 0), endTime = LocalTime.of(10, 0)),
            aTemperatureInterval(startTime = LocalTime.of(9, 0), endTime = LocalTime.of(11, 0))
        )

        // When
        val result = sut.execute(HeatingProfileName.of("Sbagliato"), outOfRange, overlapping)

        // Then
        withClue("the temperature should be reported before the overlap") {
            result.shouldBeLeft() shouldBe ScheduleTemperatureOutOfRange(outOfRange)
        }
    }

    @Test
    fun `execute() returns OverlappingIntervals and stores no profile when intervals overlap`() {
        // Given
        val overlapping = listOf(
            aTemperatureInterval(startTime = LocalTime.of(7, 0), endTime = LocalTime.of(9, 0), days = setOf(MONDAY)),
            aTemperatureInterval(startTime = LocalTime.of(8, 0), endTime = LocalTime.of(10, 0), days = setOf(MONDAY))
        )

        // When
        val result = sut.execute(HeatingProfileName.of("Sbagliato"), aScheduleTemperature(), overlapping)

        // Then
        result.shouldBeLeft() shouldBe OverlappingIntervals
        withClue("a rejected profile should not be stored") {
            profilesRepository.storedProfiles().shouldBeEmpty()
        }
    }

    @Test
    fun `execute() returns HeatingProfileNameConflict and keeps the stored profile when the name is in use`() {
        // Given
        val stored = aHeatingProfile(name = "Antigelo")
        profilesRepository.givenProfile(stored)

        // When
        val result = sut.execute(HeatingProfileName.of(" ANTIGELO "), aScheduleTemperature(), emptyList())

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileNameConflict
        withClue("only the profile that already had the name should be stored") {
            profilesRepository.storedProfiles() shouldContainExactly listOf(stored)
        }
    }
}
