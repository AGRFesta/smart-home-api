package org.agrfesta.sh.api.core.domain.heating

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory

class HeatingProfileNameTest {

    @Test
    fun `of() removes the surrounding spaces and keeps the case`() {
        // Given
        val raw = " Notte Fredda "

        // When
        val name = HeatingProfileName.of(raw)

        // Then
        withClue("the name should lose its surrounding spaces and keep its upper case letters") {
            name.value shouldBe "Notte Fredda"
        }
    }

    @TestFactory
    fun `of() rejects a blank name`() = listOf("", "   ").map { blank ->
        dynamicTest("'$blank' is rejected") {
            // When
            val exception = shouldThrow<IllegalArgumentException> { HeatingProfileName.of(blank) }

            // Then
            withClue("the message should say that the name is blank") {
                exception.message shouldBe "The name of a heating profile must not be blank"
            }
        }
    }

    @Test
    fun `of() rejects a name longer than 100 characters`() {
        // Given
        val tooLong = "a".repeat(101)

        // When
        val exception = shouldThrow<IllegalArgumentException> { HeatingProfileName.of(tooLong) }

        // Then
        withClue("the message should contain the maximum length") {
            exception.message shouldBe "The name of a heating profile must not exceed 100 characters"
        }
    }

    @Test
    fun `of() accepts a name of 100 characters, without counting the surrounding spaces`() {
        // Given
        val longest = "a".repeat(100)

        // When
        val name = HeatingProfileName.of(" $longest ")

        // Then
        withClue("the name should keep its 100 characters") { name.value shouldBe longest }
    }

    @TestFactory
    fun `of() rejects a name with a control character`() = listOf(
        "a NUL character" to "Anti\u0000gelo",
        "a line break" to "Anti\ngelo"
    ).map { (case, raw) ->
        dynamicTest("a name with $case is rejected") {
            // When
            val exception = shouldThrow<IllegalArgumentException> { HeatingProfileName.of(raw) }

            // Then
            withClue("the message should say that control characters are not allowed") {
                exception.message shouldBe "The name of a heating profile must not contain control characters"
            }
        }
    }
}
