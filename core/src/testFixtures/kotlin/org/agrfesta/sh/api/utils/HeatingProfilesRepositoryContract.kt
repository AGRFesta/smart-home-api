package org.agrfesta.sh.api.utils

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingProfilesRepository
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileNameConflict
import org.agrfesta.sh.api.domain.aHeatingProfile
import org.agrfesta.sh.api.domain.aTemperatureInterval
import org.junit.jupiter.api.Test
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY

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
}
