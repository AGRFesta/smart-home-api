package org.agrfesta.sh.api.cache.adapters

import com.fasterxml.jackson.databind.ObjectMapper
import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.agrfesta.sh.api.cache.dto.toCacheDto
import org.agrfesta.sh.api.core.application.ports.outbounds.Cache
import org.agrfesta.sh.api.core.application.ports.outbounds.sensors.SensorsCurrentReadingsRepository
import org.agrfesta.sh.api.core.domain.failures.ReadingsLookupError
import org.agrfesta.sh.api.domain.aSensor
import org.agrfesta.sh.api.utils.SensorsCurrentReadingsRepositoryContract
import org.agrfesta.test.mothers.aRandomThermoHygroData
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired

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

    @Test fun `save() stores serialized ThermoHygroDataCacheDto at the sensor's cache key`() {
        val sensor = aSensor()
        val data = aRandomThermoHygroData()

        adapter.save(sensor, data).shouldBeRight()

        cache.get(sensor.getThermoHygroKey()).shouldBeRight() shouldBe
            objectMapper.writeValueAsString(data.toCacheDto())
    }
}
