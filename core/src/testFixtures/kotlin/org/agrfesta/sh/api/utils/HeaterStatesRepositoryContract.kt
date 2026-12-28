package org.agrfesta.sh.api.utils

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.DevicesRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeaterStatesRepository
import org.agrfesta.sh.api.core.domain.failures.HeaterStatesRepositoryError
import org.agrfesta.sh.api.domain.anActuatorProviderData
import org.junit.jupiter.api.Test
import java.util.UUID

/**
 * Domain outcomes of [HeaterStatesRepository], run on every implementation of the port.
 * Every test starts from empty repositories; the device that the foreign key requires is created through
 * [devices].
 * `docs/TDD_WORKFLOW.md` § Contract tests of a fake owns the rules of a contract test.
 */
abstract class HeaterStatesRepositoryContract {

    protected abstract val sut: HeaterStatesRepository
    protected abstract val devices: DevicesRepository

    // save()

    @Test
    fun `save() Replaces the state stored for the same heater`() {
        val heaterId = storedHeater()
        sut.save(heaterId, isOn = true).shouldBeRight()

        sut.save(heaterId, isOn = false).shouldBeRight()

        sut.findAll().shouldBeRight() shouldBe mapOf(heaterId to false)
    }

    @Test
    fun `save() Returns HeaterStatesRepositoryError when the heater is not a persisted device`() {
        sut.save(UUID.randomUUID(), isOn = true).shouldBeLeft() shouldBe HeaterStatesRepositoryError
    }

    // findAll()

    @Test
    fun `findAll() Returns the state stored for a heater`() {
        val heaterId = storedHeater()
        sut.save(heaterId, isOn = true).shouldBeRight()

        sut.findAll().shouldBeRight() shouldBe mapOf(heaterId to true)
    }

    @Test
    fun `findAll() Returns each stored state and leaves out a heater whose state was never stored`() {
        val onId = storedHeater()
        val offId = storedHeater()
        storedHeater()
        sut.save(onId, isOn = true).shouldBeRight()
        sut.save(offId, isOn = false).shouldBeRight()

        sut.findAll().shouldBeRight() shouldBe mapOf(onId to true, offId to false)
    }

    private fun storedHeater(): UUID =
        UUID.randomUUID().also { devices.create(it, anActuatorProviderData()).shouldBeRight() }
}
