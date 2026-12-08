package org.agrfesta.sh.api.persistence.jdbc.adapters

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.comparables.shouldBeEqualComparingTo
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.every
import org.agrfesta.sh.api.TestContainersConfig.Companion.PREPARE_THRESHOLD
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.settings.TemperatureSettingsRepository
import org.agrfesta.sh.api.core.domain.commons.Temperature
import org.agrfesta.sh.api.core.domain.failures.AreaNotFound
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
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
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

    // deleteAreaSetting

    @Test
    fun `deleteAreaSetting() Returns HeatingScheduleRepositoryError on database error`() {
        every { tempSettingsRepo.deleteByByAreaId(any()) } throws object : DataAccessException("db error") {}

        sut.deleteAreaSetting(UUID.randomUUID())
            .shouldBeLeft()
            .shouldBe(HeatingScheduleRepositoryError)
    }

    // existsByAreaId

    @Test
    fun `existsByAreaId() Returns HeatingScheduleRepositoryError on database error`() {
        every { tempSettingsRepo.existsSettingByAreaId(any()) } throws object : DataAccessException("db error") {}

        sut.existsByAreaId(UUID.randomUUID())
            .shouldBeLeft()
            .shouldBe(HeatingScheduleRepositoryError)
    }

    // persistAreaTemperatureSetting

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun `persistAreaTemperatureSetting() returns HeatingScheduleRepositoryError when called outside transaction`() {
        val setting = anAreaTemperatureSetting(areaId = UUID.randomUUID())

        sut.persistAreaTemperatureSetting(setting)
            .shouldBeLeft()
            .shouldBe(HeatingScheduleRepositoryError)
    }

    @Test
    fun `persistAreaTemperatureSetting() Persists setting root without intervals`() {
        every { timeProvider.now() } returns Instant.now()
        val area = anArea(name = aRandomUniqueString()).also { areasRepo.persist(it) }
        val setting = anAreaTemperatureSetting(areaId = area.uuid, temperatureSchedule = emptySet())

        sut.persistAreaTemperatureSetting(setting).shouldBeRight()

        val saved = tempSettingsRepo.findSettingByAreaId(area.uuid).shouldNotBeNull()
        saved.areaUuid shouldBe area.uuid
        saved.defaultTemperature shouldBeEqualComparingTo setting.defaultTemperature.value
        tempIntervalsRepo.findAllByArea(area.uuid).shouldBeEmpty()
    }

    @ParameterizedTest
    @ValueSource(strings = ["84", "84.5", "-3.25"])
    fun `persistAreaTemperatureSetting() Persists a default temperature equal by value whatever the scale`(
        value: String
    ) {
        every { timeProvider.now() } returns Instant.now()
        val area = anArea(name = aRandomUniqueString()).also { areasRepo.persist(it) }
        val setting = anAreaTemperatureSetting(
            areaId = area.uuid,
            defaultTemperature = Temperature.of(value),
            temperatureSchedule = emptySet()
        )

        sut.persistAreaTemperatureSetting(setting).shouldBeRight()

        // Past PREPARE_THRESHOLD executions pgjdbc reads DOUBLE PRECISION in binary form: 84 comes back as 84.0.
        repeat(PREPARE_THRESHOLD + 1) { tempSettingsRepo.findSettingByAreaId(area.uuid) }
        val saved = tempSettingsRepo.findSettingByAreaId(area.uuid).shouldNotBeNull()
        saved.defaultTemperature shouldBeEqualComparingTo setting.defaultTemperature.value
    }

    @Test
    fun `persistAreaTemperatureSetting() Persists setting root and intervals`() {
        every { timeProvider.now() } returns Instant.now()
        val area = anArea(name = aRandomUniqueString()).also { areasRepo.persist(it) }
        val interval1 = aTemperatureInterval()
        val interval2 = aTemperatureInterval()
        val setting = anAreaTemperatureSetting(areaId = area.uuid, temperatureSchedule = setOf(interval1, interval2))

        sut.persistAreaTemperatureSetting(setting).shouldBeRight()

        val saved = tempSettingsRepo.findSettingByAreaId(area.uuid).shouldNotBeNull()
        saved.areaUuid shouldBe area.uuid
        saved.defaultTemperature shouldBeEqualComparingTo setting.defaultTemperature.value
        tempIntervalsRepo.findAllByArea(area.uuid) shouldHaveSize 2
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

    @Test
    fun `persistAreaTemperatureSetting() Persists the days of each interval`() {
        every { timeProvider.now() } returns Instant.now()
        val area = anArea(name = aRandomUniqueString()).also { areasRepo.persist(it) }
        val weekend = aTemperatureInterval(days = setOf(SATURDAY, SUNDAY))
        val setting = anAreaTemperatureSetting(areaId = area.uuid, temperatureSchedule = setOf(weekend))

        sut.persistAreaTemperatureSetting(setting).shouldBeRight()

        withClue("the stored interval should keep its days") {
            tempIntervalsRepo.findAllByArea(area.uuid).single().days shouldBe setOf(SATURDAY, SUNDAY)
        }
    }

    @Test
    fun `persistAreaTemperatureSetting() Returns AreaNotFound when area does not exist`() {
        val missingAreaId = UUID.randomUUID()
        val setting = anAreaTemperatureSetting(areaId = missingAreaId)

        sut.persistAreaTemperatureSetting(setting)
            .shouldBeLeft()
            .shouldBeInstanceOf<AreaNotFound>()
            .missingAreaId shouldBe missingAreaId
    }

    @Test
    fun `persistAreaTemperatureSetting() returns HeatingScheduleRepositoryError on db error while persisting root`() {
        every { timeProvider.now() } returns Instant.now()
        val area = anArea(name = aRandomUniqueString()).also { areasRepo.persist(it) }
        val setting = anAreaTemperatureSetting(areaId = area.uuid, temperatureSchedule = emptySet())
        every { tempSettingsRepo.save(any()) } throws object : DataAccessException("db error") {}

        sut.persistAreaTemperatureSetting(setting)
            .shouldBeLeft()
            .shouldBe(HeatingScheduleRepositoryError)
    }

    @Test
    fun `persistAreaTemperatureSetting() returns HeatingScheduleRepositoryError on db error persisting an interval`() {
        every { timeProvider.now() } returns Instant.now()
        val area = anArea(name = aRandomUniqueString()).also { areasRepo.persist(it) }
        val setting = anAreaTemperatureSetting(areaId = area.uuid, temperatureSchedule = setOf(aTemperatureInterval()))
        every { tempIntervalsRepo.save(any()) } throws object : DataAccessException("db error") {}

        sut.persistAreaTemperatureSetting(setting)
            .shouldBeLeft()
            .shouldBe(HeatingScheduleRepositoryError)
    }
}
