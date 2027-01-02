package org.agrfesta.sh.api.core.domain.heating

import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.devices.ActuatorStatus
import org.junit.jupiter.api.Test
import java.util.UUID

class HeatingDecisionTest {

    @Test
    fun `decideHeaterCommand() returns NONE when there are no areas`() {
        // Given
        val areas = emptyList<HeatableAreaSnapshot>()

        // When
        val command = decideHeaterCommand(areas)

        // Then
        command shouldBe HeaterCommand.NONE
    }

    @Test
    fun `decideHeaterCommand() returns ON when an area is below its target range`() {
        // Given
        val area = aSnapshot(
            current = Temperature.of("18"),
            target = Temperature.of("20") // current < target - HYSTERESIS(1°C)
        )

        // When
        val command = decideHeaterCommand(listOf(area))

        // Then
        command shouldBe HeaterCommand.ON
    }

    @Test
    fun `decideHeaterCommand() returns OFF when all areas are above their target range`() {
        // Given
        val areas = listOf(
            aSnapshot(current = Temperature.of("22"), target = Temperature.of("20")),
            aSnapshot(current = Temperature.of("25"), target = Temperature.of("20"))
        ) // each current > target + HYSTERESIS(1°C)

        // When
        val command = decideHeaterCommand(areas)

        // Then
        withClue("no area requires heating (all above target + hysteresis) -> heater OFF") {
            command shouldBe HeaterCommand.OFF
        }
    }

    @Test
    fun `decideHeaterCommand() returns ON when an in-band area has heater status ON`() {
        // Given
        val area = aSnapshot(
            current = Temperature.of("20.5"),
            target = Temperature.of("20"), // in-band: target - H .. target + H
            heaterStatus = ActuatorStatus.ON
        )

        // When
        val command = decideHeaterCommand(listOf(area))

        // Then
        withClue("in-band area with heater ON keeps requiring heat -> heater ON") {
            command shouldBe HeaterCommand.ON
        }
    }

    @Test
    fun `decideHeaterCommand() returns OFF when an in-band area has heater status OFF`() {
        // Given
        val area = aSnapshot(
            current = Temperature.of("19.5"),
            target = Temperature.of("20"), // in-band: target - H .. target + H
            heaterStatus = ActuatorStatus.OFF
        )

        // When
        val command = decideHeaterCommand(listOf(area))

        // Then
        withClue("in-band area with heater OFF does not require heat -> heater OFF") {
            command shouldBe HeaterCommand.OFF
        }
    }

    @Test
    fun `decideHeaterCommand() returns ON when an in-band area has undefined heater and current at or below target`() {
        // Given
        val area = aSnapshot(
            current = Temperature.of("20"),
            target = Temperature.of("20"), // in-band, current <= target
            heaterStatus = ActuatorStatus.UNDEFINED
        )

        // When
        val command = decideHeaterCommand(listOf(area))

        // Then
        withClue("in-band area, undefined heater, current <= target -> requires heat -> heater ON") {
            command shouldBe HeaterCommand.ON
        }
    }

    @Test
    fun `decideHeaterCommand() returns OFF when an in-band area has undefined heater and current above target`() {
        // Given
        val area = aSnapshot(
            current = Temperature.of("20.5"),
            target = Temperature.of("20"), // in-band, current > target
            heaterStatus = ActuatorStatus.UNDEFINED
        )

        // When
        val command = decideHeaterCommand(listOf(area))

        // Then
        withClue("in-band area, undefined heater, current > target -> no heat -> heater OFF") {
            command shouldBe HeaterCommand.OFF
        }
    }

    @Test
    fun `decideHeaterCommand() returns OFF when the only area has an unavailable current temperature`() {
        // Given
        val area = aSnapshot(
            current = null, // reading unavailable
            target = Temperature.of("20")
        )

        // When
        val command = decideHeaterCommand(listOf(area))

        // Then
        withClue("unavailable current temperature is treated as not requiring heat -> heater OFF") {
            command shouldBe HeaterCommand.OFF
        }
    }

    @Test
    fun `decideHeaterCommand() returns OFF when the only area has no target temperature`() {
        // Given
        val area = aSnapshot(
            current = Temperature.of("18"),
            target = null // no target configured
        )

        // When
        val command = decideHeaterCommand(listOf(area))

        // Then
        withClue("an area with no target temperature does not require heat -> heater OFF") {
            command shouldBe HeaterCommand.OFF
        }
    }
}

private fun aSnapshot(
    current: Temperature? = null,
    target: Temperature? = null,
    heaterStatus: ActuatorStatus = ActuatorStatus.UNDEFINED,
    areaId: UUID = UUID.randomUUID()
) = HeatableAreaSnapshot(areaId, current, target, heaterStatus)
