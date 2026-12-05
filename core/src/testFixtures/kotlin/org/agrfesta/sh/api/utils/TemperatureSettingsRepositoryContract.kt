package org.agrfesta.sh.api.utils

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.settings.TemperatureSettingsRepository
import org.agrfesta.sh.api.core.domain.failures.AreaNotFound
import org.agrfesta.sh.api.domain.aTemperatureInterval
import org.agrfesta.sh.api.domain.anArea
import org.agrfesta.sh.api.domain.anAreaTemperatureSetting
import org.agrfesta.test.mothers.aRandomTemperature
import org.agrfesta.test.mothers.aRandomUniqueString
import org.junit.jupiter.api.Test
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.util.UUID

/**
 * Domain outcomes of [TemperatureSettingsRepository], run on every implementation of the port.
 * Every test starts from empty repositories; the area that the foreign key requires is created through
 * [areas]. The schedule is a set: the intervals are compared in any order.
 * `docs/TDD_WORKFLOW.md` § Contract tests of a fake owns the rules of a contract test.
 */
abstract class TemperatureSettingsRepositoryContract {

    protected abstract val sut: TemperatureSettingsRepository
    protected abstract val areas: AreasRepository

    // createSetting()

    @Test
    fun `createSetting() Returns AreaNotFound when area is missing`() {
        val setting = anAreaTemperatureSetting(areaId = UUID.randomUUID())

        sut.createSetting(setting)
            .shouldBeLeft()
            .shouldBeInstanceOf<AreaNotFound>()
            .missingAreaId shouldBe setting.areaId
    }

    @Test
    fun `createSetting() Creates setting without intervals`() {
        val areaId = storedArea()
        val setting = anAreaTemperatureSetting(areaId = areaId, temperatureSchedule = emptySet())

        sut.createSetting(setting).shouldBeRight()

        val stored = sut.findAreaSetting(areaId).shouldBeRight().shouldNotBeNull()
        withClue("the stored setting should belong to the area") { stored.areaId shouldBe areaId }
        withClue("the stored default temperature should be the one created") {
            stored.defaultTemperature shouldBe setting.defaultTemperature
        }
        withClue("the stored schedule should have no interval") { stored.temperatureSchedule.shouldBeEmpty() }
    }

    @Test
    fun `createSetting() Creates setting with intervals`() {
        val areaId = storedArea()
        val intervals = setOf(aTemperatureInterval(), aTemperatureInterval())
        val setting = anAreaTemperatureSetting(areaId = areaId, temperatureSchedule = intervals)

        sut.createSetting(setting).shouldBeRight()

        withClue("the stored schedule should hold every interval created") {
            sut.findAreaSetting(areaId).shouldBeRight().shouldNotBeNull()
                .temperatureSchedule shouldContainExactlyInAnyOrder intervals
        }
    }

    @Test
    fun `createSetting() Stores the days of each interval`() {
        val areaId = storedArea()
        val weekend = aTemperatureInterval(days = setOf(SATURDAY, SUNDAY))
        val monday = aTemperatureInterval(days = setOf(MONDAY))
        val setting = anAreaTemperatureSetting(areaId = areaId, temperatureSchedule = setOf(weekend, monday))

        sut.createSetting(setting).shouldBeRight()

        withClue("each stored interval should keep the days it was created with") {
            sut.findAreaSetting(areaId).shouldBeRight().shouldNotBeNull()
                .temperatureSchedule shouldContainExactlyInAnyOrder setOf(weekend, monday)
        }
    }

    @Test
    fun `createSetting() Replaces existing setting for area`() {
        val areaId = storedArea()
        val original = anAreaTemperatureSetting(areaId = areaId, temperatureSchedule = setOf(aTemperatureInterval()))
        sut.createSetting(original).shouldBeRight()
        val newTemperature = aRandomTemperature()
        val replacement = anAreaTemperatureSetting(
            areaId = areaId,
            defaultTemperature = newTemperature,
            temperatureSchedule = emptySet()
        )

        sut.createSetting(replacement).shouldBeRight()

        val stored = sut.findAreaSetting(areaId).shouldBeRight().shouldNotBeNull()
        withClue("the stored default temperature should be the one of the replacement") {
            stored.defaultTemperature shouldBe newTemperature
        }
        withClue("the intervals of the replaced setting should be gone") {
            stored.temperatureSchedule.shouldBeEmpty()
        }
    }

    // findAreaSetting()

    @Test
    fun `findAreaSetting() Returns null when no setting exists for area`() {
        val areaId = storedArea()

        sut.findAreaSetting(areaId)
            .shouldBeRight()
            .shouldBeNull()
    }

    @Test
    fun `findAreaSetting() Returns setting with no intervals`() {
        val areaId = storedArea()
        val setting = anAreaTemperatureSetting(areaId = areaId, temperatureSchedule = emptySet())
        sut.createSetting(setting).shouldBeRight()

        val result = sut.findAreaSetting(areaId)
            .shouldBeRight()
            .shouldNotBeNull()

        result.areaId shouldBe areaId
        result.defaultTemperature shouldBe setting.defaultTemperature
        result.temperatureSchedule.shouldBeEmpty()
    }

    @Test
    fun `findAreaSetting() Returns setting with intervals`() {
        val areaId = storedArea()
        val intervals = setOf(aTemperatureInterval(), aTemperatureInterval())
        val setting = anAreaTemperatureSetting(areaId = areaId, temperatureSchedule = intervals)
        sut.createSetting(setting).shouldBeRight()

        val result = sut.findAreaSetting(areaId)
            .shouldBeRight()
            .shouldNotBeNull()

        result.areaId shouldBe areaId
        result.defaultTemperature shouldBe setting.defaultTemperature
        result.temperatureSchedule shouldContainExactlyInAnyOrder intervals
    }

    // deleteAreaSetting()

    @Test
    fun `deleteAreaSetting() Deletes existing setting`() {
        val areaId = storedArea()
        val setting = anAreaTemperatureSetting(areaId = areaId, temperatureSchedule = setOf(aTemperatureInterval()))
        sut.createSetting(setting).shouldBeRight()

        sut.deleteAreaSetting(areaId).shouldBeRight()

        withClue("the area should have no setting after the deletion") {
            sut.findAreaSetting(areaId).shouldBeRight().shouldBeNull()
        }
    }

    @Test
    fun `deleteAreaSetting() Succeeds when no setting exists for area`() {
        sut.deleteAreaSetting(UUID.randomUUID()).shouldBeRight()
    }

    // existsByAreaId()

    @Test
    fun `existsByAreaId() Returns false when no setting exists for area`() {
        val areaId = storedArea()

        sut.existsByAreaId(areaId)
            .shouldBeRight()
            .shouldBe(false)
    }

    @Test
    fun `existsByAreaId() Returns true when setting exists for area`() {
        val areaId = storedArea()
        sut.createSetting(anAreaTemperatureSetting(areaId = areaId, temperatureSchedule = emptySet()))
            .shouldBeRight()

        sut.existsByAreaId(areaId)
            .shouldBeRight()
            .shouldBe(true)
    }

    @Test
    fun `existsByAreaId() Returns false when area does not exist in database`() {
        sut.existsByAreaId(UUID.randomUUID())
            .shouldBeRight()
            .shouldBe(false)
    }

    private fun storedArea(): UUID =
        anArea(name = aRandomUniqueString()).also { areas.save(it).shouldBeRight() }.uuid
}
