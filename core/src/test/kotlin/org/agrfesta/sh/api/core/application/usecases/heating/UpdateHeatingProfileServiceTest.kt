package org.agrfesta.sh.api.core.application.usecases.heating

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import io.mockk.verify
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingEvaluationRequester
import org.agrfesta.sh.api.core.application.ports.outbounds.home.HomeStateRefreshPublisher
import org.agrfesta.sh.api.core.application.readmodels.heating.HeatingProfileView
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileNameConflict
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileNotFound
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileRepositoryError
import org.agrfesta.sh.api.core.domain.failures.OverlappingIntervals
import org.agrfesta.sh.api.core.domain.failures.ScheduleTemperatureOutOfRange
import org.agrfesta.sh.api.core.domain.heating.HeatingProfile
import org.agrfesta.sh.api.core.domain.heating.HeatingProfileName
import org.agrfesta.sh.api.domain.aHeatingProfile
import org.agrfesta.sh.api.domain.aTemperatureInterval
import org.agrfesta.sh.api.utils.FakeHeatingProfilesRepository
import org.junit.jupiter.api.Test
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.LocalTime
import java.util.UUID

class UpdateHeatingProfileServiceTest {

    private val profilesRepository = FakeHeatingProfilesRepository()
    private val homeStateRefreshPublisher: HomeStateRefreshPublisher = mockk(relaxUnitFun = true)
    private val heatingEvaluationRequester: HeatingEvaluationRequester = mockk(relaxUnitFun = true)

    private val sut = UpdateHeatingProfileService(
        profilesRepository,
        homeStateRefreshPublisher,
        heatingEvaluationRequester
    )

    private val work = aHeatingProfile(
        name = "Lavoro",
        defaultTemperature = Temperature.of("18"),
        intervals = setOf(aTemperatureInterval(days = setOf(MONDAY)))
    )

    init {
        profilesRepository.givenProfile(work)
    }

    @Test
    fun `execute() replaces the name and the schedule of the profile, and returns it with the same id`() {
        // Given
        val name = HeatingProfileName.of("Ufficio")
        val defaultTemperature = Temperature.of("19")
        val saturday = aTemperatureInterval(days = setOf(SATURDAY))

        // When
        val view = sut.execute(work.uuid, name, defaultTemperature, listOf(saturday)).shouldBeRight()

        // Then
        val office = HeatingProfile(work.uuid, name, defaultTemperature, setOf(saturday))
        withClue("the repository should hold only the new values, under the same id") {
            profilesRepository.storedProfiles() shouldContainExactly listOf(office)
        }
        withClue("the returned profile should be the stored one") {
            view shouldBe HeatingProfileView.from(office)
        }
    }

    @Test
    fun `execute() requests a heating evaluation and a home state refresh after a successful update`() {
        // When
        sut.execute(work.uuid, work.name, Temperature.of("8"), emptyList()).shouldBeRight()

        // Then
        verify(exactly = 1) { heatingEvaluationRequester.request() }
        verify(exactly = 1) { homeStateRefreshPublisher.publish() }
    }

    @Test
    fun `execute() returns ScheduleTemperatureOutOfRange and changes nothing for a default of 200`() {
        // Given
        val outOfRange = Temperature.of("200")

        // When
        val result = sut.execute(work.uuid, work.name, outOfRange, emptyList())

        // Then
        result.shouldBeLeft() shouldBe ScheduleTemperatureOutOfRange(outOfRange)
        assertNothingChanged()
    }

    @Test
    fun `execute() returns OverlappingIntervals and changes nothing when intervals overlap`() {
        // Given
        val overlapping = listOf(
            aTemperatureInterval(startTime = LocalTime.of(7, 0), endTime = LocalTime.of(9, 0), days = setOf(MONDAY)),
            aTemperatureInterval(startTime = LocalTime.of(8, 0), endTime = LocalTime.of(10, 0), days = setOf(MONDAY))
        )

        // When
        val result = sut.execute(work.uuid, work.name, work.defaultTemperature, overlapping)

        // Then
        result.shouldBeLeft() shouldBe OverlappingIntervals
        assertNothingChanged()
    }

    @Test
    fun `execute() returns HeatingProfileNameConflict and changes nothing when another profile has the name`() {
        // Given
        val frostProtection = aHeatingProfile(name = "Antigelo")
        profilesRepository.givenProfile(frostProtection)

        // When
        val result = sut.execute(work.uuid, HeatingProfileName.of("antigelo"), Temperature.of("8"), emptyList())

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileNameConflict
        assertNothingChanged(work, frostProtection)
    }

    @Test
    fun `execute() returns HeatingProfileNotFound and changes nothing when the profile does not exist`() {
        // Given
        val missingProfileId = UUID.randomUUID()

        // When
        val result = sut.execute(missingProfileId, HeatingProfileName.of("Ufficio"), Temperature.of("8"), emptyList())

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileNotFound(missingProfileId)
        assertNothingChanged()
    }

    @Test
    fun `execute() returns HeatingProfileRepositoryError and changes nothing when the update cannot be stored`() {
        // Given
        profilesRepository.givenUpdateFails()

        // When
        val result = sut.execute(work.uuid, work.name, Temperature.of("8"), emptyList())

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileRepositoryError
        assertNothingChanged()
    }

    private fun assertNothingChanged(vararg stored: HeatingProfile = arrayOf(work)) {
        withClue("the stored profiles should be left as they were") {
            profilesRepository.storedProfiles() shouldContainExactly stored.toList()
        }
        verify(exactly = 0) { heatingEvaluationRequester.request() }
        verify(exactly = 0) { homeStateRefreshPublisher.publish() }
    }
}
