package org.agrfesta.sh.api.utils

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.AreaHeatingProfilesRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingProfilesRepository
import org.agrfesta.sh.api.core.domain.failures.AreaNotFound
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileInUse
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileNotFound
import org.agrfesta.sh.api.core.domain.heating.HeatingProfile
import org.agrfesta.sh.api.domain.aHeatingProfile
import org.agrfesta.sh.api.domain.aTemperatureInterval
import org.agrfesta.sh.api.domain.anArea
import org.agrfesta.test.mothers.aRandomUniqueString
import org.junit.jupiter.api.Test
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.util.UUID

/**
 * Domain outcomes of [AreaHeatingProfilesRepository], run on every implementation of the port.
 * Every test starts from empty repositories; the area and the profile that the foreign keys require are
 * created through [areas] and [profiles].
 * `docs/TDD_WORKFLOW.md` § Contract tests of a fake owns the rules of a contract test.
 */
abstract class AreaHeatingProfilesRepositoryContract {

    protected abstract val sut: AreaHeatingProfilesRepository
    protected abstract val areas: AreasRepository
    protected abstract val profiles: HeatingProfilesRepository

    // assign()

    @Test
    fun `assign() Makes the area follow the profile, with its intervals`() {
        // Given
        val areaId = storedArea()
        val work = storedProfile(
            aHeatingProfile(
                intervals = setOf(
                    aTemperatureInterval(days = setOf(MONDAY)),
                    aTemperatureInterval(days = setOf(SATURDAY, SUNDAY))
                )
            )
        )
        storedProfile(aHeatingProfile(intervals = setOf(aTemperatureInterval())))

        // When
        sut.assign(areaId, work.uuid).shouldBeRight()

        // Then
        withClue("the area should follow the assigned profile, with the intervals of that profile only") {
            sut.findProfileOf(areaId).shouldBeRight() shouldBe work
        }
    }

    @Test
    fun `assign() Replaces the profile the area follows`() {
        // Given
        val areaId = storedArea()
        val work = storedProfile()
        val frostProtection = storedProfile()
        sut.assign(areaId, work.uuid).shouldBeRight()

        // When
        sut.assign(areaId, frostProtection.uuid).shouldBeRight()

        // Then
        withClue("the area should follow only the last assigned profile") {
            sut.findProfileOf(areaId).shouldBeRight() shouldBe frostProtection
        }
    }

    @Test
    fun `assign() Returns AreaNotFound when the area is missing`() {
        // Given
        val missingAreaId = UUID.randomUUID()
        val profile = storedProfile()

        // When
        val result = sut.assign(missingAreaId, profile.uuid)

        // Then
        result.shouldBeLeft() shouldBe AreaNotFound(missingAreaId)
    }

    @Test
    fun `assign() Returns HeatingProfileNotFound when the profile is missing, and keeps the previous one`() {
        // Given
        val areaId = storedArea()
        val work = storedProfile()
        sut.assign(areaId, work.uuid).shouldBeRight()
        val missingProfileId = UUID.randomUUID()

        // When
        val result = sut.assign(areaId, missingProfileId)

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileNotFound(missingProfileId)
        withClue("the area should still follow the profile assigned before the failure") {
            sut.findProfileOf(areaId).shouldBeRight() shouldBe work
        }
    }

    @Test
    fun `assign() Leaves the other areas on the profile they follow`() {
        // Given
        val livingRoomId = storedArea()
        val bedroomId = storedArea()
        val frostProtection = storedProfile()
        val work = storedProfile()
        sut.assign(livingRoomId, frostProtection.uuid).shouldBeRight()
        sut.assign(bedroomId, frostProtection.uuid).shouldBeRight()

        // When
        sut.assign(bedroomId, work.uuid).shouldBeRight()

        // Then
        withClue("the living room should still follow the profile it shared with the bedroom") {
            sut.findProfileOf(livingRoomId).shouldBeRight() shouldBe frostProtection
        }
        withClue("the bedroom should follow the new profile") {
            sut.findProfileOf(bedroomId).shouldBeRight() shouldBe work
        }
    }

    // findProfileOf()

    @Test
    fun `findProfileOf() Returns null when the area follows no profile`() {
        // Given
        val areaId = storedArea()

        // When
        val result = sut.findProfileOf(areaId)

        // Then
        withClue("an area that was never assigned should follow no profile") {
            result.shouldBeRight() shouldBe null
        }
    }

    // findNamesOfAreasFollowing()

    @Test
    fun `findNamesOfAreasFollowing() Returns the name of every area that follows that profile, and no other`() {
        // Given
        val frostProtection = storedProfile()
        val work = storedProfile()
        sut.assign(storedArea(name = "Soggiorno"), frostProtection.uuid).shouldBeRight()
        sut.assign(storedArea(name = "Camera"), frostProtection.uuid).shouldBeRight()
        sut.assign(storedArea(name = "Studio"), work.uuid).shouldBeRight()
        storedArea(name = "Bagno")

        // When
        val result = sut.findNamesOfAreasFollowing(frostProtection.uuid)

        // Then
        withClue("only the two areas that follow the profile should be named") {
            result.shouldBeRight() shouldContainExactlyInAnyOrder listOf("Soggiorno", "Camera")
        }
    }

    // remove()

    @Test
    fun `remove() Makes the area follow no profile`() {
        // Given
        val areaId = storedArea()
        sut.assign(areaId, storedProfile().uuid).shouldBeRight()

        // When
        sut.remove(areaId).shouldBeRight()

        // Then
        withClue("the area should follow no profile after the removal") {
            sut.findProfileOf(areaId).shouldBeRight() shouldBe null
        }
    }

    @Test
    fun `remove() Succeeds when the area follows no profile`() {
        // Given
        val areaId = storedArea()

        // When
        val result = sut.remove(areaId)

        // Then
        result.shouldBeRight()
        withClue("the area should still follow no profile") {
            sut.findProfileOf(areaId).shouldBeRight() shouldBe null
        }
    }

    // Deletion of a followed profile

    @Test
    fun `Deleting a profile that an area follows returns HeatingProfileInUse and changes nothing`() {
        // Given
        val areaId = storedArea()
        val frostProtection = storedProfile()
        sut.assign(areaId, frostProtection.uuid).shouldBeRight()

        // When
        val result = profiles.delete(frostProtection.uuid)

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileInUse
        withClue("the area should still follow the profile, which should still be stored") {
            sut.findProfileOf(areaId).shouldBeRight() shouldBe frostProtection
        }
    }

    @Test
    fun `Deleting a profile succeeds after the deletion of the only area that followed it`() {
        // Given
        val areaId = storedArea()
        val frostProtection = storedProfile()
        sut.assign(areaId, frostProtection.uuid).shouldBeRight()
        areas.deleteAreaById(areaId).shouldBeRight()

        // When
        profiles.delete(frostProtection.uuid).shouldBeRight()

        // Then
        withClue("the profile should no longer be stored") {
            profiles.findAll().shouldBeRight().shouldBeEmpty()
        }
    }

    private fun storedArea(name: String = aRandomUniqueString()): UUID =
        anArea(name = name).also { areas.save(it).shouldBeRight() }.uuid

    private fun storedProfile(profile: HeatingProfile = aHeatingProfile()): HeatingProfile =
        profile.also { profiles.create(it).shouldBeRight() }
}
