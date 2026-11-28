package org.agrfesta.sh.api.utils

import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.DeviceBatteryRepository
import org.agrfesta.sh.api.domain.aSensor
import org.junit.jupiter.api.Test

/**
 * Domain outcomes of [DeviceBatteryRepository], run on every implementation of the port.
 * Every test expects an empty repository at its start, and the contract does not clear it: each
 * implementing test class must return a new [sut] or clean the storage before each test.
 * The expiry of a stored level stays out of the contract.
 * `docs/TDD_WORKFLOW.md` § Contract tests of a fake owns the rules of a contract test.
 */
abstract class DeviceBatteryRepositoryContract {

    protected abstract val sut: DeviceBatteryRepository

    @Test fun `findBy() returns Right(null) when no battery is cached for the device`() {
        val device = aSensor()

        sut.findBy(device).shouldBeRight().shouldBeNull()
    }

    @Test fun `findBy() returns the cached battery level for the device`() {
        val device = aSensor()
        sut.save(device, 88).shouldBeRight()

        sut.findBy(device).shouldBeRight() shouldBe 88
    }

    @Test fun `findBy() returns Right(null) when another device has a battery value but this one does not`() {
        val device = aSensor()
        val otherDevice = aSensor()
        sut.save(otherDevice, 88).shouldBeRight()

        sut.findBy(device).shouldBeRight().shouldBeNull()
    }

    @Test fun `save() overwrites a previously stored battery level for the same device`() {
        val device = aSensor()
        sut.save(device, 50).shouldBeRight()

        sut.save(device, 88).shouldBeRight()

        sut.findBy(device).shouldBeRight() shouldBe 88
    }
}
