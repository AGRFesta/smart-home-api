package org.agrfesta.sh.api.utils

import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.application.ports.outbounds.sensors.SensorsCurrentReadingsRepository
import org.agrfesta.sh.api.domain.aSensor
import org.agrfesta.test.mothers.aRandomThermoHygroData
import org.junit.jupiter.api.Test

/**
 * Domain outcomes of [SensorsCurrentReadingsRepository], run on every implementation of the port.
 * Every test expects an empty repository at its start, and the contract does not clear it: each
 * implementing test class must return a new [sut] or clean the storage before each test.
 * `docs/TDD_WORKFLOW.md` § Contract tests of a fake owns the rules of a contract test.
 */
abstract class SensorsCurrentReadingsRepositoryContract {

    protected abstract val sut: SensorsCurrentReadingsRepository

    @Test fun `findBy() returns Right(null) when no data is cached for the sensor`() {
        val sensor = aSensor()

        sut.findBy(sensor).shouldBeRight().shouldBeNull()
    }

    @Test fun `findBy() returns the cached ThermoHygroData for the sensor`() {
        val sensor = aSensor()
        val data = aRandomThermoHygroData()
        sut.save(sensor, data).shouldBeRight()

        sut.findBy(sensor).shouldBeRight() shouldBe data
    }

    @Test fun `findBy() returns Right(null) when another sensor has data but this one does not`() {
        val sensor = aSensor()
        val otherSensor = aSensor()
        sut.save(otherSensor, aRandomThermoHygroData()).shouldBeRight()

        sut.findBy(sensor).shouldBeRight().shouldBeNull()
    }

    @Test fun `save() overwrites previously stored data for the same sensor`() {
        val sensor = aSensor()
        val first = aRandomThermoHygroData()
        val second = aRandomThermoHygroData()
        sut.save(sensor, first).shouldBeRight()

        sut.save(sensor, second).shouldBeRight()

        sut.findBy(sensor).shouldBeRight() shouldBe second
    }
}
