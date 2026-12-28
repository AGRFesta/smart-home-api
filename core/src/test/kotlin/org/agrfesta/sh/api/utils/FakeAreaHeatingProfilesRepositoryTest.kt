package org.agrfesta.sh.api.utils

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileInUse
import org.agrfesta.sh.api.domain.aHeatingProfile
import org.agrfesta.sh.api.domain.anArea
import org.junit.jupiter.api.Test

/**
 * The infrastructure failures of [FakeAreaHeatingProfilesRepository], which
 * [AreaHeatingProfilesRepositoryContract] leaves out.
 */
class FakeAreaHeatingProfilesRepositoryTest {
    private val areas = FakeAreasRepository()
    private val profiles = FakeHeatingProfilesRepository()
    private val sut = FakeAreaHeatingProfilesRepository(areas, profiles)

    @Test
    fun `Deleting a followed profile returns HeatingProfileInUse and keeps it when area reads fail`() {
        // Given
        val area = anArea().also { areas.givenArea(it) }
        val profile = aHeatingProfile().also { profiles.givenProfile(it) }
        sut.givenFollows(area.uuid, profile.uuid)
        areas.givenReadFails()

        // When
        val result = profiles.delete(profile.uuid)

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileInUse
        withClue("the followed profile should still be stored") {
            profiles.storedProfiles() shouldContainExactly listOf(profile)
        }
    }
}
