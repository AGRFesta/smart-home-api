package org.agrfesta.sh.api.cache.adapters

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.agrfesta.sh.api.cache.dto.toCacheDto
import org.agrfesta.sh.api.core.application.ports.outbounds.Cache
import org.agrfesta.sh.api.core.application.ports.outbounds.sensors.SensorsCurrentReadingsRepository
import org.agrfesta.sh.api.core.domain.commons.Percentage
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.commons.ThermoHygroData
import org.agrfesta.sh.api.core.domain.failures.ReadingsLookupError
import org.agrfesta.sh.api.domain.aSensor
import org.agrfesta.sh.api.utils.SensorsCurrentReadingsRepositoryContract
import org.agrfesta.test.mothers.aRandomThermoHygroData
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import tools.jackson.databind.ObjectMapper

class SensorsCurrentReadingsCacheAdapterTest : AbstractCacheAdapterTest() {

    @Autowired private lateinit var adapter: SensorsCurrentReadingsCacheAdapter
    @Autowired private lateinit var cache: Cache
    @Autowired private lateinit var objectMapper: ObjectMapper

    @Nested
    inner class Contract : SensorsCurrentReadingsRepositoryContract() {
        override val sut: SensorsCurrentReadingsRepository get() = adapter
    }

    @Test fun `findBy() returns Left(ReadingsLookupError) when cached value is malformed JSON`() {
        val sensor = aSensor()
        cache.set(sensor.getThermoHygroKey(), "not-valid-json")

        adapter.findBy(sensor)
            .shouldBeLeft()
            .shouldBeInstanceOf<ReadingsLookupError>()
    }

    @Test fun `findBy() reads a value cached in the format the adapter has always written`() {
        // Given: a literal value, so a change of the JSON format cannot go unnoticed
        val sensor = aSensor()
        cache.set(sensor.getThermoHygroKey(), """{"temperature":21.5,"relativeHumidity":0.48}""")

        // When
        val result = adapter.findBy(sensor)

        // Then
        withClue("a value written before a deploy should still be read after it") {
            result.shouldBeRight() shouldBe ThermoHygroData(
                temperature = Temperature.of("21.5"),
                relativeHumidity = Percentage.of("0.48"),
            )
        }
    }

    @Test fun `save() stores serialized ThermoHygroDataCacheDto at the sensor's cache key`() {
        val sensor = aSensor()
        val data = aRandomThermoHygroData()

        adapter.save(sensor, data).shouldBeRight()

        cache.get(sensor.getThermoHygroKey()).shouldBeRight() shouldBe
            objectMapper.writeValueAsString(data.toCacheDto())
    }
}
