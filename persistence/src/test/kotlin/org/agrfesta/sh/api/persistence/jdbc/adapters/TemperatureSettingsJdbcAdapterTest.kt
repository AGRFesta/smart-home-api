package org.agrfesta.sh.api.persistence.jdbc.adapters

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.comparables.shouldBeEqualComparingTo
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.mockk.every
import org.agrfesta.sh.api.TestContainersConfig.Companion.PREPARE_THRESHOLD
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.settings.TemperatureSettingsRepository
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.failures.HeatingScheduleRepositoryError
import org.agrfesta.sh.api.domain.aTemperatureInterval
import org.agrfesta.sh.api.domain.anArea
import org.agrfesta.sh.api.domain.anAreaTemperatureSetting
import org.agrfesta.sh.api.utils.TemperatureSettingsRepositoryContract
import org.agrfesta.test.mothers.aRandomUniqueString
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataAccessException
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.util.*

class TemperatureSettingsJdbcAdapterTest : AbstractJdbcAdapterTest() {

    @Autowired private lateinit var sut: TemperatureSettingsJdbcAdapter
    @Autowired private lateinit var areasAdapter: AreasJdbcAdapter
    @Autowired private lateinit var jdbcTemplate: NamedParameterJdbcTemplate

    @Nested
    inner class Contract : TemperatureSettingsRepositoryContract() {
        override val sut: TemperatureSettingsRepository get() = this@TemperatureSettingsJdbcAdapterTest.sut
        override val areas: AreasRepository get() = areasAdapter

        @BeforeEach
        fun stubAreaCreationInstant() {
            every { timeProvider.now() } returns Instant.now()
        }
    }

    // createSetting

    @ParameterizedTest
    @ValueSource(strings = ["84", "84.5", "-3.25"])
    fun `createSetting() Persists a default temperature equal by value whatever the scale`(value: String) {
        every { timeProvider.now() } returns Instant.now()
        val area = anArea(name = aRandomUniqueString()).also { areasRepo.persist(it) }
        val setting = anAreaTemperatureSetting(
            areaId = area.uuid,
            defaultTemperature = Temperature.of(value),
            temperatureSchedule = emptySet()
        )

        sut.createSetting(setting).shouldBeRight()

        // Past PREPARE_THRESHOLD executions pgjdbc reads DOUBLE PRECISION in binary form: 84 comes back as 84.0.
        repeat(PREPARE_THRESHOLD + 1) { tempSettingsRepo.findSettingByAreaId(area.uuid) }
        val saved = tempSettingsRepo.findSettingByAreaId(area.uuid).shouldNotBeNull()
        saved.defaultTemperature shouldBeEqualComparingTo setting.defaultTemperature.value
    }

    @Test
    fun `createSetting() returns HeatingScheduleRepositoryError on db error while persisting root`() {
        every { timeProvider.now() } returns Instant.now()
        val area = anArea(name = aRandomUniqueString()).also { areasRepo.persist(it) }
        val setting = anAreaTemperatureSetting(areaId = area.uuid, temperatureSchedule = emptySet())
        every { tempSettingsRepo.save(any()) } throws object : DataAccessException("db error") {}

        sut.createSetting(setting)
            .shouldBeLeft()
            .shouldBe(HeatingScheduleRepositoryError)
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun `createSetting() Leaves the previous schedule intact when saving an interval fails`() {
        // Given
        every { timeProvider.now() } returns Instant.now()
        val area = anArea(name = aRandomUniqueString()).also { areasRepo.persist(it) }
        val previous = anAreaTemperatureSetting(
            areaId = area.uuid,
            defaultTemperature = Temperature.of("20"),
            temperatureSchedule = setOf(aTemperatureInterval())
        )
        sut.createSetting(previous).shouldBeRight()
        every { tempIntervalsRepo.save(any()) } throws object : DataAccessException("db error") {}
        val replacement = anAreaTemperatureSetting(
            areaId = area.uuid,
            defaultTemperature = Temperature.of("18"),
            temperatureSchedule = setOf(aTemperatureInterval())
        )

        // When
        val result = sut.createSetting(replacement)

        // Then
        result.shouldBeLeft() shouldBe HeatingScheduleRepositoryError
        withClue("a failed replacement should leave the previous schedule stored") {
            sut.findAreaSetting(area.uuid).shouldBeRight() shouldBe previous
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun `createSetting() Saves no schedule when saving an interval fails on an area without one`() {
        // Given
        every { timeProvider.now() } returns Instant.now()
        val area = anArea(name = aRandomUniqueString()).also { areasRepo.persist(it) }
        every { tempIntervalsRepo.save(any()) } throws object : DataAccessException("db error") {}
        val setting = anAreaTemperatureSetting(areaId = area.uuid, temperatureSchedule = setOf(aTemperatureInterval()))

        // When
        val result = sut.createSetting(setting)

        // Then
        result.shouldBeLeft() shouldBe HeatingScheduleRepositoryError
        withClue("a failed creation should leave the area without a schedule") {
            sut.findAreaSetting(area.uuid).shouldBeRight() shouldBe null
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun `createSetting() Leaves the previous schedule intact when the existence check fails`() {
        // Given
        every { timeProvider.now() } returns Instant.now()
        val area = anArea(name = aRandomUniqueString()).also { areasRepo.persist(it) }
        val previous = anAreaTemperatureSetting(
            areaId = area.uuid,
            defaultTemperature = Temperature.of("20"),
            temperatureSchedule = setOf(aTemperatureInterval())
        )
        sut.createSetting(previous).shouldBeRight()
        every { tempSettingsRepo.existsSettingByAreaId(area.uuid) } throws object : DataAccessException("db error") {}
        val replacement = anAreaTemperatureSetting(
            areaId = area.uuid,
            defaultTemperature = Temperature.of("18"),
            temperatureSchedule = setOf(aTemperatureInterval())
        )

        // When
        val result = sut.createSetting(replacement)

        // Then
        result.shouldBeLeft() shouldBe HeatingScheduleRepositoryError
        withClue("a failed existence check should leave the previous schedule stored") {
            sut.findAreaSetting(area.uuid).shouldBeRight() shouldBe previous
        }
    }

    // deleteAreaSetting

    @Test
    fun `deleteAreaSetting() Returns HeatingScheduleRepositoryError on database error`() {
        every { tempSettingsRepo.deleteByByAreaId(any()) } throws object : DataAccessException("db error") {}

        sut.deleteAreaSetting(UUID.randomUUID())
            .shouldBeLeft()
            .shouldBe(HeatingScheduleRepositoryError)
    }

    // findAreaSetting

    @Test
    fun `findAreaSetting() Reads an interval stored without days as holding every day of the week`() {
        every { timeProvider.now() } returns Instant.now()
        val area = anArea(name = aRandomUniqueString()).also { areasRepo.persist(it) }
        sut.createSetting(anAreaTemperatureSetting(areaId = area.uuid, temperatureSchedule = emptySet()))
            .shouldBeRight()
        jdbcTemplate.update(
            """
            INSERT INTO smart_home.temperature_interval (uuid, area_uuid, start_time, end_time, temperature)
            VALUES (:uuid, :areaUuid, '22:00', '06:30', 17.0)
            """.trimIndent(),
            mapOf("uuid" to UUID.randomUUID(), "areaUuid" to area.uuid)
        )

        val interval = sut.findAreaSetting(area.uuid).shouldBeRight().shouldNotBeNull().temperatureSchedule.single()

        withClue("an interval stored without days should hold from monday to sunday") {
            interval.days shouldBe DayOfWeek.entries.toSet()
        }
        withClue("the interval should keep its times") {
            interval.startTime shouldBe LocalTime.of(22, 0)
            interval.endTime shouldBe LocalTime.of(6, 30)
        }
    }

    @Test
    fun `findAreaSetting() Returns HeatingScheduleRepositoryError when a stored interval has equal times`() {
        // Given
        every { timeProvider.now() } returns Instant.now()
        val area = anArea(name = aRandomUniqueString()).also { areasRepo.persist(it) }
        sut.createSetting(anAreaTemperatureSetting(areaId = area.uuid, temperatureSchedule = emptySet()))
            .shouldBeRight()
        jdbcTemplate.update(
            """
            INSERT INTO smart_home.temperature_interval (uuid, area_uuid, start_time, end_time, temperature)
            VALUES (:uuid, :areaUuid, '07:00', '07:00', 17.0)
            """.trimIndent(),
            mapOf("uuid" to UUID.randomUUID(), "areaUuid" to area.uuid)
        )

        // When
        val result = sut.findAreaSetting(area.uuid)

        // Then
        result.shouldBeLeft() shouldBe HeatingScheduleRepositoryError
    }
}
