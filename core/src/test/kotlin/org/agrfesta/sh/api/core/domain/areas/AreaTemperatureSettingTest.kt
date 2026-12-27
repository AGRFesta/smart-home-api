package org.agrfesta.sh.api.core.domain.areas

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.DayOfWeek.THURSDAY
import java.time.DayOfWeek.TUESDAY
import java.time.DayOfWeek.WEDNESDAY
import java.time.LocalTime
import java.util.UUID

class AreaTemperatureSettingTest {
    private val defaultTemperature = Temperature.of("19.0")
    private val intervalTemperature = Temperature.of("21.0")
    private val workingDays = setOf(MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY)

    private fun settingWith(vararg intervals: TemperatureInterval) = AreaTemperatureSetting(
        areaId = UUID.randomUUID(),
        defaultTemperature = defaultTemperature,
        temperatureSchedule = intervals.toSet()
    )

    @Test
    fun `TemperatureInterval rejects an interval that starts where it ends`() {
        // When
        val exception = shouldThrow<IllegalArgumentException> {
            TemperatureInterval(intervalTemperature, LocalTime.of(7, 0), LocalTime.of(7, 0), setOf(MONDAY))
        }

        // Then
        withClue("the message should say that the interval starts and ends at the same time") {
            exception.message shouldBe "An interval starts and ends at the same time."
        }
    }

    @TestFactory
    fun `TemperatureInterval rejects a temperature outside 5 to 30 degrees`() = listOf("4.99", "30.01").map { value ->
        dynamicTest("$value °C is rejected") {
            // Given
            val outOfRange = Temperature.of(value)

            // When
            val exception = shouldThrow<IllegalArgumentException> {
                TemperatureInterval(outOfRange, LocalTime.of(7, 0), LocalTime.of(9, 0), setOf(MONDAY))
            }

            // Then
            withClue("the message should contain the rejected value and the two limits") {
                exception.message shouldBe "Invalid schedule temperature $value, expected from 5 to 30 °C"
            }
        }
    }

    @TestFactory
    fun `TemperatureInterval accepts the limits 5 and 30 degrees`() = listOf("5", "30").map { value ->
        dynamicTest("$value °C is accepted") {
            // Given
            val limit = Temperature.of(value)

            // When
            val interval = TemperatureInterval(limit, LocalTime.of(7, 0), LocalTime.of(9, 0), setOf(MONDAY))

            // Then
            withClue("the interval should hold the limit as its temperature") {
                interval.temperature shouldBe limit
            }
        }
    }

    @TestFactory
    fun `AreaTemperatureSetting rejects a default temperature outside 5 to 30 degrees`() =
        listOf("4.99", "30.01").map { value ->
            dynamicTest("$value °C is rejected") {
                // Given
                val outOfRange = Temperature.of(value)

                // When
                val exception = shouldThrow<IllegalArgumentException> {
                    AreaTemperatureSetting(UUID.randomUUID(), outOfRange, emptySet())
                }

                // Then
                withClue("the message should contain the rejected value and the two limits") {
                    exception.message shouldBe "Invalid schedule temperature $value, expected from 5 to 30 °C"
                }
            }
        }

    @TestFactory
    fun `AreaTemperatureSetting accepts a default temperature that rounds to a value from 5 to 30 degrees`() =
        listOf("5" to "5", "30" to "30", "30.004" to "30").map { (value, held) ->
            dynamicTest("$value °C is accepted as $held °C") {
                // Given
                val accepted = Temperature.of(value)

                // When
                val setting = AreaTemperatureSetting(UUID.randomUUID(), accepted, emptySet())

                // Then
                withClue("the setting should hold the default temperature rounded to two decimals") {
                    setting.defaultTemperature shouldBe Temperature.of(held)
                }
            }
        }

    @Test
    fun `targetTemperatureAt() returns the default temperature on a day the matching interval does not declare`() {
        // Given
        val setting = settingWith(
            TemperatureInterval(intervalTemperature, LocalTime.of(7, 0), LocalTime.of(9, 0), workingDays)
        )

        // When
        val target = setting.targetTemperatureAt(SATURDAY, LocalTime.of(8, 0))

        // Then
        withClue("saturday 08:00 should fall back to the default, the interval holds monday to friday only") {
            target shouldBe defaultTemperature
        }
    }

    @Test
    fun `targetTemperatureAt() returns the temperature of the interval that declares the day and holds the time`() {
        // Given
        val setting = settingWith(
            TemperatureInterval(intervalTemperature, LocalTime.of(7, 0), LocalTime.of(9, 0), workingDays),
            TemperatureInterval(intervalTemperature, LocalTime.of(8, 30), LocalTime.of(11, 0), setOf(SATURDAY, SUNDAY))
        )

        // When
        val mondayTarget = setting.targetTemperatureAt(MONDAY, LocalTime.of(8, 0))
        val saturdayTarget = setting.targetTemperatureAt(SATURDAY, LocalTime.of(9, 0))

        // Then
        withClue("monday 08:00 should take the working days interval") {
            mondayTarget shouldBe intervalTemperature
        }
        withClue("saturday 09:00 should take the weekend interval") {
            saturdayTarget shouldBe intervalTemperature
        }
    }

    @Test
    fun `targetTemperatureAt() applies an interval that crosses midnight to the morning after its day`() {
        // Given
        val nightTemperature = Temperature.of("17.0")
        val setting = settingWith(
            TemperatureInterval(nightTemperature, LocalTime.of(23, 0), LocalTime.of(7, 0), setOf(FRIDAY))
        )

        // When
        val target = setting.targetTemperatureAt(SATURDAY, LocalTime.of(6, 0))

        // Then
        withClue("saturday 06:00 should belong to the friday interval 23:00 - 07:00") {
            target shouldBe nightTemperature
        }
    }

    @Test
    fun `targetTemperatureAt() does not apply an interval that crosses midnight to the morning of its own day`() {
        // Given
        val setting = settingWith(
            TemperatureInterval(Temperature.of("17.0"), LocalTime.of(23, 0), LocalTime.of(7, 0), setOf(FRIDAY))
        )

        // When
        val target = setting.targetTemperatureAt(FRIDAY, LocalTime.of(6, 0))

        // Then
        withClue("friday 06:00 should be the default, thursday is not a day of the interval") {
            target shouldBe defaultTemperature
        }
    }

    @Test
    fun `targetTemperatureAt() excludes the end time of an interval that crosses midnight`() {
        // Given
        val setting = settingWith(
            TemperatureInterval(Temperature.of("17.0"), LocalTime.of(23, 0), LocalTime.of(7, 0), setOf(FRIDAY))
        )

        // When
        val target = setting.targetTemperatureAt(SATURDAY, LocalTime.of(7, 0))

        // Then
        withClue("saturday 07:00 should be the default, the end of the interval is excluded") {
            target shouldBe defaultTemperature
        }
    }

    @Test
    fun `targetTemperatureAt() applies a sunday interval that crosses midnight to monday morning`() {
        // Given
        val nightTemperature = Temperature.of("17.0")
        val setting = settingWith(
            TemperatureInterval(nightTemperature, LocalTime.of(23, 0), LocalTime.of(7, 0), setOf(SUNDAY))
        )

        // When
        val target = setting.targetTemperatureAt(MONDAY, LocalTime.of(6, 0))

        // Then
        withClue("monday 06:00 should belong to the sunday interval 23:00 - 07:00") {
            target shouldBe nightTemperature
        }
    }

    @Test
    fun `targetTemperatureAt() ends an interval that ends at 00 00 at midnight`() {
        // Given
        val setting = settingWith(
            TemperatureInterval(Temperature.of("17.0"), LocalTime.of(22, 0), LocalTime.MIDNIGHT, setOf(FRIDAY))
        )

        // When
        val target = setting.targetTemperatureAt(SATURDAY, LocalTime.of(0, 30))

        // Then
        withClue("saturday 00:30 should be the default, the friday interval 22:00 - 00:00 ends at midnight") {
            target shouldBe defaultTemperature
        }
    }
}
