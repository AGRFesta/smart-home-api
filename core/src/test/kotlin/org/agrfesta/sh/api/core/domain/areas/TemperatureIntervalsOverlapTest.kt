package org.agrfesta.sh.api.core.domain.areas

import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.DayOfWeek.THURSDAY
import java.time.DayOfWeek.TUESDAY
import java.time.DayOfWeek.WEDNESDAY
import java.time.LocalTime

class TemperatureIntervalsOverlapTest {

    private fun interval(start: String, end: String, vararg days: DayOfWeek) = TemperatureInterval(
        temperature = Temperature.of("20.0"),
        startTime = LocalTime.parse(start),
        endTime = LocalTime.parse(end),
        days = days.toSet()
    )

    @Test
    fun `hasOverlap() is false for intervals with the same times on different days`() {
        // Given
        val intervals = listOf(
            interval("07:00", "09:00", MONDAY),
            interval("07:00", "09:00", TUESDAY)
        )

        // When
        val overlap = intervals.hasOverlap()

        // Then
        withClue("monday 07:00 - 09:00 and tuesday 07:00 - 09:00 should not overlap") {
            overlap shouldBe false
        }
    }

    @Test
    fun `hasOverlap() is true when an interval that crosses midnight overlaps one of the day after`() {
        // Given
        val intervals = listOf(
            interval("23:00", "07:00", FRIDAY),
            interval("06:00", "09:00", SATURDAY)
        )

        // When
        val overlap = intervals.hasOverlap()

        // Then
        withClue("friday 23:00 - 07:00 and saturday 06:00 - 09:00 should overlap on saturday 06:00 - 07:00") {
            overlap shouldBe true
        }
    }

    @Test
    fun `hasOverlap() is false when an interval that crosses midnight ends where one of the day after starts`() {
        // Given
        val intervals = listOf(
            interval("23:00", "07:00", FRIDAY),
            interval("07:00", "09:00", SATURDAY)
        )

        // When
        val overlap = intervals.hasOverlap()

        // Then
        withClue("friday 23:00 - 07:00 and saturday 07:00 - 09:00 should not overlap, the end is excluded") {
            overlap shouldBe false
        }
    }

    @Test
    fun `hasOverlap() is false when an interval ends at 00 00 and one of the day after starts at 00 00`() {
        // Given
        val intervals = listOf(
            interval("22:00", "00:00", FRIDAY),
            interval("00:00", "07:00", SATURDAY)
        )

        // When
        val overlap = intervals.hasOverlap()

        // Then
        withClue("friday 22:00 - 00:00 and saturday 00:00 - 07:00 should not overlap") {
            overlap shouldBe false
        }
    }

    @Test
    fun `hasOverlap() is false for intervals with overlapping times on disjoint days`() {
        // Given
        val intervals = listOf(
            interval("07:00", "09:00", MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY),
            interval("08:30", "11:00", SATURDAY, SUNDAY)
        )

        // When
        val overlap = intervals.hasOverlap()

        // Then
        withClue("monday to friday 07:00 - 09:00 and the weekend 08:30 - 11:00 should not overlap") {
            overlap shouldBe false
        }
    }

    @Test
    fun `hasOverlap() is true when a sunday interval that crosses midnight overlaps one of monday`() {
        // Given
        val intervals = listOf(
            interval("23:00", "07:00", SUNDAY),
            interval("06:00", "09:00", MONDAY)
        )

        // When
        val overlap = intervals.hasOverlap()

        // Then
        withClue("sunday 23:00 - 07:00 and monday 06:00 - 09:00 should overlap on monday 06:00 - 07:00") {
            overlap shouldBe true
        }
    }
}
