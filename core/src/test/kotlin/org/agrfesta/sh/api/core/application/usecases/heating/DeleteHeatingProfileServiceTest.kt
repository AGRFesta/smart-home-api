package org.agrfesta.sh.api.core.application.usecases.heating

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileDeletionStorageFailure
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileFollowedByAreas
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileNotFound
import org.agrfesta.sh.api.core.domain.heating.HeatingProfile
import org.agrfesta.sh.api.domain.aHeatingProfile
import org.agrfesta.sh.api.domain.anArea
import org.agrfesta.sh.api.utils.FakeAreaHeatingProfilesRepository
import org.agrfesta.sh.api.utils.FakeAreasRepository
import org.agrfesta.sh.api.utils.FakeHeatingProfilesRepository
import org.junit.jupiter.api.Test
import java.util.UUID

class DeleteHeatingProfileServiceTest {

    private val areasRepository = FakeAreasRepository()
    private val heatingProfilesRepository = FakeHeatingProfilesRepository()
    private val areaHeatingProfilesRepository =
        FakeAreaHeatingProfilesRepository(areasRepository, heatingProfilesRepository)

    private val sut = DeleteHeatingProfileService(heatingProfilesRepository, areaHeatingProfilesRepository)

    private val frostProtection = aHeatingProfile(name = "Antigelo")

    @Test
    fun `execute() deletes a profile that no area follows`() {
        // Given
        val weekend = aHeatingProfile(name = "Weekend")
        heatingProfilesRepository.givenProfile(frostProtection, weekend)

        // When
        val result = sut.execute(weekend.uuid)

        // Then
        result.shouldBeRight()
        withClue("only the other profile should be stored") {
            heatingProfilesRepository.storedProfiles() shouldContainExactly listOf(frostProtection)
        }
    }

    @Test
    fun `execute() returns HeatingProfileNotFound when the profile does not exist`() {
        // Given
        val missingProfileId = UUID.randomUUID()

        // When
        val result = sut.execute(missingProfileId)

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileNotFound(missingProfileId)
    }

    @Test
    fun `execute() returns the sorted names of the areas that follow the profile, and keeps the profile`() {
        // Given
        heatingProfilesRepository.givenProfile(frostProtection)
        givenAreaFollowing(frostProtection, areaName = "Soggiorno")
        givenAreaFollowing(frostProtection, areaName = "bagno")
        givenAreaFollowing(frostProtection, areaName = "Camera")

        // When
        val result = sut.execute(frostProtection.uuid)

        // Then
        withClue("the names should be sorted ignoring case") {
            result.shouldBeLeft() shouldBe HeatingProfileFollowedByAreas(listOf("bagno", "Camera", "Soggiorno"))
        }
        withClue("the profile should still be stored") {
            heatingProfilesRepository.storedProfiles() shouldContainExactly listOf(frostProtection)
        }
    }

    @Test
    fun `execute() returns HeatingProfileDeletionStorageFailure when the profile cannot be deleted`() {
        // Given
        heatingProfilesRepository.givenProfile(frostProtection)
        heatingProfilesRepository.givenDeleteFails()

        // When
        val result = sut.execute(frostProtection.uuid)

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileDeletionStorageFailure
    }

    @Test
    fun `execute() returns HeatingProfileDeletionStorageFailure when the areas that follow it cannot be read`() {
        // Given
        heatingProfilesRepository.givenProfile(frostProtection)
        givenAreaFollowing(frostProtection, areaName = "Soggiorno")
        areaHeatingProfilesRepository.givenReadFails()

        // When
        val result = sut.execute(frostProtection.uuid)

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileDeletionStorageFailure
    }

    private fun givenAreaFollowing(profile: HeatingProfile, areaName: String) {
        val area = anArea(name = areaName)
        areasRepository.givenArea(area)
        areaHeatingProfilesRepository.givenFollows(area.uuid, profile.uuid)
    }
}
