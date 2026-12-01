package org.agrfesta.sh.api.utils

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.application.ports.outbounds.devices.DevicesRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.sensors.SensorsHistoryDataRepository
import org.agrfesta.sh.api.core.domain.devices.SensorDataType.HUMIDITY
import org.agrfesta.sh.api.core.domain.devices.SensorDataType.TEMPERATURE
import org.agrfesta.sh.api.core.domain.devices.SensorHistoryData
import org.agrfesta.sh.api.core.domain.failures.SensorHistoryRepositoryError
import org.agrfesta.sh.api.domain.aSensorProviderData
import org.agrfesta.test.mothers.aRandomHumidity
import org.agrfesta.test.mothers.aRandomTemperature
import org.agrfesta.test.mothers.nowNoMills
import org.junit.jupiter.api.Test
import java.util.UUID

/**
 * Domain outcomes of [SensorsHistoryDataRepository], run on every implementation of the port.
 * Every test starts from empty repositories; the sensor that the foreign key requires is created through
 * [devices].
 * `docs/TDD_WORKFLOW.md` § Contract tests of a fake owns the rules of a contract test.
 */
abstract class SensorsHistoryDataRepositoryContract {

    protected abstract val sut: SensorsHistoryDataRepository
    protected abstract val devices: DevicesRepository

    // persistTemperature()

    @Test
    fun `persistTemperature() Persists temperature reading for sensor`() {
        val sensorUuid = storedSensor()
        val time = nowNoMills()
        val temperature = aRandomTemperature()

        sut.persistTemperature(sensorUuid, time, temperature).shouldBeRight()

        withClue("the history of the sensor should hold the temperature at its instant") {
            sut.findBySensor(sensorUuid).shouldBeRight() shouldContainExactly
                listOf(SensorHistoryData(time = time, type = TEMPERATURE, value = temperature.value))
        }
    }

    @Test
    fun `persistTemperature() Returns SensorHistoryRepositoryError when sensor is missing`() {
        sut.persistTemperature(UUID.randomUUID(), nowNoMills(), aRandomTemperature())
            .shouldBeLeft() shouldBe SensorHistoryRepositoryError
    }

    // persistHumidity()

    @Test
    fun `persistHumidity() Persists humidity reading for sensor`() {
        val sensorUuid = storedSensor()
        val time = nowNoMills()
        val humidity = aRandomHumidity()

        sut.persistHumidity(sensorUuid, time, humidity).shouldBeRight()

        withClue("the history of the sensor should hold the humidity at its instant") {
            sut.findBySensor(sensorUuid).shouldBeRight() shouldContainExactly
                listOf(SensorHistoryData(time = time, type = HUMIDITY, value = humidity.value))
        }
    }

    @Test
    fun `persistHumidity() Returns SensorHistoryRepositoryError when sensor is missing`() {
        sut.persistHumidity(UUID.randomUUID(), nowNoMills(), aRandomHumidity())
            .shouldBeLeft() shouldBe SensorHistoryRepositoryError
    }

    // findBySensor()

    @Test
    fun `findBySensor() Returns empty collection when no history exists for sensor`() {
        val sensorUuid = storedSensor()

        sut.findBySensor(sensorUuid)
            .shouldBeRight()
            .shouldBeEmpty()
    }

    @Test
    fun `findBySensor() Returns all history data for sensor`() {
        val sensorUuid = storedSensor()
        val time = nowNoMills()
        val temperature = aRandomTemperature()
        val humidity = aRandomHumidity()
        sut.persistTemperature(sensorUuid, time, temperature).shouldBeRight()
        sut.persistHumidity(sensorUuid, time, humidity).shouldBeRight()

        sut.findBySensor(sensorUuid).shouldBeRight() shouldContainExactlyInAnyOrder listOf(
            SensorHistoryData(time = time, type = TEMPERATURE, value = temperature.value),
            SensorHistoryData(time = time, type = HUMIDITY, value = humidity.value)
        )
    }

    @Test
    fun `findBySensor() Returns readings ordered by time when stored in another order`() {
        val sensorUuid = storedSensor()
        val later = nowNoMills()
        val earlier = later.minusSeconds(60)
        val laterTemperature = aRandomTemperature()
        val earlierTemperature = aRandomTemperature()
        sut.persistTemperature(sensorUuid, later, laterTemperature).shouldBeRight()
        sut.persistTemperature(sensorUuid, earlier, earlierTemperature).shouldBeRight()

        withClue("the history should list the earlier reading first") {
            sut.findBySensor(sensorUuid).shouldBeRight() shouldContainExactly listOf(
                SensorHistoryData(time = earlier, type = TEMPERATURE, value = earlierTemperature.value),
                SensorHistoryData(time = later, type = TEMPERATURE, value = laterTemperature.value)
            )
        }
    }

    private fun storedSensor(): UUID =
        UUID.randomUUID().also { devices.create(it, aSensorProviderData()).shouldBeRight() }
}
