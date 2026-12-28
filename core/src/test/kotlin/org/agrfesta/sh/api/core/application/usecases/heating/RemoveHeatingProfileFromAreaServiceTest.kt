package org.agrfesta.sh.api.core.application.usecases.heating

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import io.mockk.verify
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingEvaluationRequester
import org.agrfesta.sh.api.core.application.ports.outbounds.home.HomeStateRefreshPublisher
import org.agrfesta.sh.api.core.domain.failures.AreaNotFound
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileRemovalStorageFailure
import org.agrfesta.sh.api.domain.aHeatingProfile
import org.agrfesta.sh.api.domain.anArea
import org.agrfesta.sh.api.utils.FakeAreaHeatingProfilesRepository
import org.agrfesta.sh.api.utils.FakeAreasRepository
import org.agrfesta.sh.api.utils.FakeHeatingProfilesRepository
import org.junit.jupiter.api.Test
import java.util.UUID

class RemoveHeatingProfileFromAreaServiceTest {

    private val areasRepository = FakeAreasRepository()
    private val heatingProfilesRepository = FakeHeatingProfilesRepository()
    private val areaHeatingProfilesRepository =
        FakeAreaHeatingProfilesRepository(areasRepository, heatingProfilesRepository)
    private val homeStateRefreshPublisher: HomeStateRefreshPublisher = mockk(relaxUnitFun = true)
    private val heatingEvaluationRequester: HeatingEvaluationRequester = mockk(relaxUnitFun = true)

    private val sut = RemoveHeatingProfileFromAreaService(
        areasRepository,
        areaHeatingProfilesRepository,
        homeStateRefreshPublisher,
        heatingEvaluationRequester
    )

    private val study = anArea(name = "Studio")
    private val frostProtection = aHeatingProfile(name = "Antigelo")

    init {
        heatingProfilesRepository.givenProfile(frostProtection)
    }

    @Test
    fun `execute() makes the area follow no profile`() {
        // Given
        areasRepository.givenArea(study)
        areaHeatingProfilesRepository.givenFollows(study.uuid, frostProtection.uuid)

        // When
        val result = sut.execute(study.uuid)

        // Then
        result.shouldBeRight()
        withClue("the area should follow no profile after the removal") {
            areaHeatingProfilesRepository.followedProfileId(study.uuid) shouldBe null
        }
    }

    @Test
    fun `execute() requests a heating evaluation and a home state refresh after a successful removal`() {
        // Given
        areasRepository.givenArea(study)
        areaHeatingProfilesRepository.givenFollows(study.uuid, frostProtection.uuid)

        // When
        sut.execute(study.uuid).shouldBeRight()

        // Then
        verify(exactly = 1) { heatingEvaluationRequester.request() }
        verify(exactly = 1) { homeStateRefreshPublisher.publish() }
    }

    @Test
    fun `execute() returns AreaNotFound when the area does not exist`() {
        // Given
        val missingAreaId = UUID.randomUUID()

        // When
        val result = sut.execute(missingAreaId)

        // Then
        result.shouldBeLeft() shouldBe AreaNotFound(missingAreaId)
    }

    @Test
    fun `execute() returns HeatingProfileRemovalStorageFailure when the area cannot be read`() {
        // Given
        areasRepository.givenArea(study)
        areasRepository.givenReadFails()

        // When
        val result = sut.execute(study.uuid)

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileRemovalStorageFailure
    }

    @Test
    fun `execute() requests no evaluation and no refresh when the removal fails`() {
        // Given
        areasRepository.givenArea(study)
        areaHeatingProfilesRepository.givenWriteFails()

        // When
        val result = sut.execute(study.uuid)

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileRemovalStorageFailure
        verify(exactly = 0) { heatingEvaluationRequester.request() }
        verify(exactly = 0) { homeStateRefreshPublisher.publish() }
    }
}
