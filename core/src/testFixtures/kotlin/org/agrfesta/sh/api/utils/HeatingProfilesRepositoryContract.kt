package org.agrfesta.sh.api.utils

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingProfilesRepository
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileNameConflict
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileNotFound
import org.agrfesta.sh.api.domain.aHeatingProfile
import org.agrfesta.sh.api.domain.aTemperatureInterval
import org.junit.jupiter.api.Test
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.util.UUID

/**
 * Domain outcomes of [HeatingProfilesRepository], run on every implementation of the port.
 * Every test starts from an empty repository.
 * `docs/TDD_WORKFLOW.md` § Contract tests of a fake owns the rules of a contract test.
 */
abstract class HeatingProfilesRepositoryContract {

    protected abstract val sut: HeatingProfilesRepository

    @Test
    fun `create() Stores a profile without intervals`() {
        // Given
        val profile = aHeatingProfile(name = "Antigelo", intervals = emptySet())

        // When
        sut.create(profile).shouldBeRight()

        // Then
        withClue("the stored profiles should be the one created") {
            sut.findAll().shouldBeRight() shouldContainExactlyInAnyOrder listOf(profile)
        }
    }

    @Test
    fun `create() Stores each profile with its own intervals and their days`() {
        // Given
        val weekend = aHeatingProfile(
            intervals = setOf(
                aTemperatureInterval(days = setOf(SATURDAY, SUNDAY)),
                aTemperatureInterval(days = setOf(MONDAY))
            )
        )
        val work = aHeatingProfile(intervals = setOf(aTemperatureInterval(days = setOf(MONDAY, FRIDAY))))

        // When
        sut.create(weekend).shouldBeRight()
        sut.create(work).shouldBeRight()

        // Then
        withClue("each stored profile should hold only the intervals it was created with") {
            sut.findAll().shouldBeRight() shouldContainExactlyInAnyOrder listOf(weekend, work)
        }
    }

    @Test
    fun `create() Returns HeatingProfileNameConflict when a stored name differs only by case, accents included`() {
        // Given
        val stored = aHeatingProfile(name = "Caffè", intervals = setOf(aTemperatureInterval()))
        sut.create(stored).shouldBeRight()
        val sameName = aHeatingProfile(name = "CAFFÈ", intervals = setOf(aTemperatureInterval()))

        // When
        val result = sut.create(sameName)

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileNameConflict
        withClue("the stored profile should be left as it was, and the rejected one should not be stored") {
            sut.findAll().shouldBeRight() shouldContainExactlyInAnyOrder listOf(stored)
        }
    }

    // update()

    @Test
    fun `update() Replaces the name, the default temperature and the intervals of that profile only`() {
        // Given
        val work = aHeatingProfile(
            name = "Lavoro",
            defaultTemperature = Temperature.of("18"),
            intervals = setOf(aTemperatureInterval(days = setOf(MONDAY)))
        )
        val weekend = aHeatingProfile(name = "Weekend", intervals = setOf(aTemperatureInterval(days = setOf(SUNDAY))))
        sut.create(work).shouldBeRight()
        sut.create(weekend).shouldBeRight()
        val office = aHeatingProfile(
            uuid = work.uuid,
            name = "Ufficio",
            defaultTemperature = Temperature.of("19"),
            intervals = setOf(aTemperatureInterval(days = setOf(FRIDAY)))
        )

        // When
        sut.update(office).shouldBeRight()

        // Then
        withClue("the updated profile should hold only the new values, and the other profile should be unchanged") {
            sut.findAll().shouldBeRight() shouldContainExactlyInAnyOrder listOf(office, weekend)
        }
    }

    @Test
    fun `update() Returns HeatingProfileNotFound when the profile is missing, and stores nothing`() {
        // Given
        val stored = aHeatingProfile()
        sut.create(stored).shouldBeRight()
        val missing = aHeatingProfile(intervals = emptySet())

        // When
        val result = sut.update(missing)

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileNotFound(missing.uuid)
        withClue("only the profile stored before the update should be stored") {
            sut.findAll().shouldBeRight() shouldContainExactlyInAnyOrder listOf(stored)
        }
    }

    @Test
    fun `update() Returns HeatingProfileNameConflict when the name of another profile differs only by case`() {
        // Given
        val frostProtection = aHeatingProfile(name = "Antigelo")
        val work = aHeatingProfile(name = "Lavoro", intervals = setOf(aTemperatureInterval(days = setOf(MONDAY))))
        sut.create(frostProtection).shouldBeRight()
        sut.create(work).shouldBeRight()
        val sameName = aHeatingProfile(
            uuid = work.uuid,
            name = "antigelo",
            intervals = setOf(aTemperatureInterval(days = setOf(FRIDAY)))
        )

        // When
        val result = sut.update(sameName)

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileNameConflict
        withClue("both profiles should be left as they were, intervals included") {
            sut.findAll().shouldBeRight() shouldContainExactlyInAnyOrder listOf(frostProtection, work)
        }
    }

    @Test
    fun `update() Accepts the name the profile already has, ignoring case`() {
        // Given
        val work = aHeatingProfile(name = "Lavoro", defaultTemperature = Temperature.of("18"))
        sut.create(work).shouldBeRight()
        val sameName = aHeatingProfile(work.uuid, name = "Lavoro", defaultTemperature = Temperature.of("19"))
        val otherCase = aHeatingProfile(work.uuid, name = "LAVORO", defaultTemperature = Temperature.of("20"))

        // When
        sut.update(sameName).shouldBeRight()
        val afterSameName = sut.findAll().shouldBeRight()
        sut.update(otherCase).shouldBeRight()
        val afterOtherCase = sut.findAll().shouldBeRight()

        // Then
        withClue("an update that keeps the name should store the new default temperature") {
            afterSameName shouldContainExactlyInAnyOrder listOf(sameName)
        }
        withClue("an update that changes only the case of the name should store the name as written") {
            afterOtherCase shouldContainExactlyInAnyOrder listOf(otherCase)
        }
    }

    // delete()

    @Test
    fun `delete() Deletes that profile only`() {
        // Given
        val frostProtection = aHeatingProfile(name = "Antigelo", intervals = setOf(aTemperatureInterval()))
        val weekend = aHeatingProfile(name = "Weekend", intervals = setOf(aTemperatureInterval()))
        sut.create(frostProtection).shouldBeRight()
        sut.create(weekend).shouldBeRight()

        // When
        sut.delete(weekend.uuid).shouldBeRight()

        // Then
        withClue("only the other profile should be stored, with its intervals") {
            sut.findAll().shouldBeRight() shouldContainExactlyInAnyOrder listOf(frostProtection)
        }
    }

    @Test
    fun `delete() Returns HeatingProfileNotFound when the profile is missing, and deletes nothing`() {
        // Given
        val stored = aHeatingProfile()
        sut.create(stored).shouldBeRight()
        val missingProfileId = UUID.randomUUID()

        // When
        val result = sut.delete(missingProfileId)

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileNotFound(missingProfileId)
        withClue("the stored profile should be left in place") {
            sut.findAll().shouldBeRight() shouldContainExactlyInAnyOrder listOf(stored)
        }
    }
}
