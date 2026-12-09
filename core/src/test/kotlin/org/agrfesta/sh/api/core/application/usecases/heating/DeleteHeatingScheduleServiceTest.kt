package org.agrfesta.sh.api.core.application.usecases.heating

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import io.mockk.verify
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingEvaluationRequester
import org.agrfesta.sh.api.core.application.ports.outbounds.home.HomeStateRefreshPublisher
import org.agrfesta.sh.api.core.domain.failures.AreaNotFound
import org.agrfesta.sh.api.core.domain.failures.HeatingScheduleDeletionStorageFailure
import org.agrfesta.sh.api.domain.anArea
import org.agrfesta.sh.api.domain.anAreaTemperatureSetting
import org.agrfesta.sh.api.utils.FakeAreasRepository
import org.agrfesta.sh.api.utils.FakeTemperatureSettingsRepository
import org.junit.jupiter.api.Test
import java.util.UUID

class DeleteHeatingScheduleServiceTest {

    private val areasRepository = FakeAreasRepository()
    private val temperatureSettingsRepository = FakeTemperatureSettingsRepository(areasRepository)
    private val homeStateRefreshPublisher: HomeStateRefreshPublisher = mockk(relaxUnitFun = true)
    private val heatingEvaluationRequester: HeatingEvaluationRequester = mockk(relaxUnitFun = true)

    private val sut = DeleteHeatingScheduleService(
        areasRepository,
        temperatureSettingsRepository,
        homeStateRefreshPublisher,
        heatingEvaluationRequester
    )

    @Test
    fun `execute() requests a heating evaluation after a successful deletion`() {
        // Given
        val areaId = UUID.randomUUID()
        areasRepository.givenArea(anArea(uuid = areaId))
        temperatureSettingsRepository.givenSetting(anAreaTemperatureSetting(areaId = areaId))

        // When
        sut.execute(areaId)

        // Then
        verify(exactly = 1) { heatingEvaluationRequester.request() }
    }

    @Test
    fun `execute() requests no heating evaluation when the deletion fails`() {
        // Given
        val areaId = UUID.randomUUID()
        areasRepository.givenArea(anArea(uuid = areaId))
        temperatureSettingsRepository.givenWriteFails()

        // When
        val result = sut.execute(areaId)

        // Then
        result.shouldBeLeft().shouldBe(HeatingScheduleDeletionStorageFailure)
        verify(exactly = 0) { heatingEvaluationRequester.request() }
    }

    @Test
    fun `execute() returns AreaNotFound when area does not exist`() {
        val areaId = UUID.randomUUID()
        temperatureSettingsRepository.givenSetting(anAreaTemperatureSetting(areaId = areaId))

        sut.execute(areaId)
            .shouldBeLeft()
            .shouldBe(AreaNotFound(areaId))

        withClue("a missing area should leave the stored setting in place") {
            temperatureSettingsRepository.storedSetting(areaId).shouldNotBeNull()
        }
    }

    @Test
    fun `execute() returns HeatingScheduleDeletionStorageFailure when area fetch fails with AreaRepositoryError`() {
        val areaId = UUID.randomUUID()
        areasRepository.givenArea(anArea(uuid = areaId))
        areasRepository.givenReadFails()
        temperatureSettingsRepository.givenSetting(anAreaTemperatureSetting(areaId = areaId))

        sut.execute(areaId)
            .shouldBeLeft()
            .shouldBe(HeatingScheduleDeletionStorageFailure)

        withClue("a failed area fetch should leave the stored setting in place") {
            temperatureSettingsRepository.storedSetting(areaId).shouldNotBeNull()
        }
    }

    @Test
    fun `execute() returns HeatingScheduleDeletionStorageFailure when deleteAreaSetting fails`() {
        val areaId = UUID.randomUUID()
        areasRepository.givenArea(anArea(uuid = areaId))
        temperatureSettingsRepository.givenWriteFails()

        sut.execute(areaId)
            .shouldBeLeft()
            .shouldBe(HeatingScheduleDeletionStorageFailure)
    }

    @Test
    fun `execute() returns Unit when area exists and deletion succeeds`() {
        val areaId = UUID.randomUUID()
        areasRepository.givenArea(anArea(uuid = areaId))
        temperatureSettingsRepository.givenSetting(anAreaTemperatureSetting(areaId = areaId))

        sut.execute(areaId).shouldBeRight()

        withClue("the setting of the area should be deleted") {
            temperatureSettingsRepository.storedSetting(areaId).shouldBeNull()
        }
    }

    @Test
    fun `execute() publishes home state refresh after a successful deletion`() {
        val areaId = UUID.randomUUID()
        areasRepository.givenArea(anArea(uuid = areaId))

        sut.execute(areaId)

        verify { homeStateRefreshPublisher.publish() }
    }

    @Test
    fun `execute() does not publish home state refresh when the deletion fails`() {
        val areaId = UUID.randomUUID()
        areasRepository.givenArea(anArea(uuid = areaId))
        temperatureSettingsRepository.givenWriteFails()

        sut.execute(areaId)

        verify(exactly = 0) { homeStateRefreshPublisher.publish() }
    }
}
