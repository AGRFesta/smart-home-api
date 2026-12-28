package org.agrfesta.sh.api.core.application.usecases.heating

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.application.readmodels.heating.HeatingProfileView
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileRetrievalStorageFailure
import org.agrfesta.sh.api.domain.aHeatingProfile
import org.agrfesta.sh.api.domain.aTemperatureInterval
import org.agrfesta.sh.api.utils.FakeHeatingProfilesRepository
import org.junit.jupiter.api.Test

class GetHeatingProfilesServiceTest {

    private val profilesRepository = FakeHeatingProfilesRepository()

    private val sut = GetHeatingProfilesService(profilesRepository)

    @Test
    fun `execute() returns every profile with its schedule, sorted by name ignoring case`() {
        // Given
        val weekend = aHeatingProfile(name = "Weekend", intervals = setOf(aTemperatureInterval()))
        val frostProtection = aHeatingProfile(name = "antigelo")
        val work = aHeatingProfile(name = "Lavoro", intervals = setOf(aTemperatureInterval()))
        profilesRepository.givenProfile(weekend, frostProtection, work)

        // When
        val profiles = sut.execute().shouldBeRight()

        // Then
        withClue("the profiles should be antigelo, Lavoro and Weekend, each with its own schedule") {
            profiles shouldContainExactly listOf(frostProtection, work, weekend).map(HeatingProfileView::from)
        }
    }

    @Test
    fun `execute() returns HeatingProfileRetrievalStorageFailure when the read fails`() {
        // Given
        profilesRepository.givenReadFails()

        // When
        val result = sut.execute()

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileRetrievalStorageFailure
    }
}
