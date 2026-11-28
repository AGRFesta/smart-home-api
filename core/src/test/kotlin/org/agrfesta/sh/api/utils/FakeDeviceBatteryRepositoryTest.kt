package org.agrfesta.sh.api.utils

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.agrfesta.sh.api.core.domain.failures.BatteryLookupError
import org.agrfesta.sh.api.domain.aSensor
import org.junit.jupiter.api.Test

/**
 * The infrastructure failures of [FakeDeviceBatteryRepository], which [DeviceBatteryRepositoryContract]
 * leaves out.
 */
class FakeDeviceBatteryRepositoryTest {
    private val sut = FakeDeviceBatteryRepository()

    // givenLookupFails()

    @Test
    fun `findBy() returns BatteryLookupError for the device whose lookup fails`() {
        val device = aSensor().also { sut.givenBatteryLevel(it, 88) }
        sut.givenLookupFails(device)

        sut.findBy(device).shouldBeLeft().shouldBeInstanceOf<BatteryLookupError>()
    }

    @Test
    fun `findBy() returns the level of another device when the lookup of one device fails`() {
        val failingDevice = aSensor()
        val otherDevice = aSensor().also { sut.givenBatteryLevel(it, 88) }
        sut.givenLookupFails(failingDevice)

        withClue("a failing lookup should concern only the device it was given for") {
            sut.findBy(otherDevice).shouldBeRight() shouldBe 88
        }
    }
}
