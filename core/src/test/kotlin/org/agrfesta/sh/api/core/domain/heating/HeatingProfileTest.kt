package org.agrfesta.sh.api.core.domain.heating

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.TestFactory
import java.util.UUID

class HeatingProfileTest {

    @TestFactory
    fun `HeatingProfile rejects a default temperature outside 5 to 30 degrees`() =
        listOf("4.99", "30.01").map { value ->
            dynamicTest("$value °C is rejected") {
                // Given
                val outOfRange = Temperature.of(value)

                // When
                val exception = shouldThrow<IllegalArgumentException> { aProfileWith(outOfRange) }

                // Then
                withClue("the message should contain the rejected value and the two limits") {
                    exception.message shouldBe "Invalid schedule temperature $value, expected from 5 to 30 °C"
                }
            }
        }

    @TestFactory
    fun `HeatingProfile accepts the limits 5 and 30 degrees`() = listOf("5", "30").map { value ->
        dynamicTest("$value °C is accepted") {
            // Given
            val limit = Temperature.of(value)

            // When
            val profile = aProfileWith(limit)

            // Then
            withClue("the profile should hold the limit as its default temperature") {
                profile.defaultTemperature shouldBe limit
            }
        }
    }

    private fun aProfileWith(defaultTemperature: Temperature) =
        HeatingProfile(UUID.randomUUID(), HeatingProfileName.of("Antigelo"), defaultTemperature, emptySet())
}
