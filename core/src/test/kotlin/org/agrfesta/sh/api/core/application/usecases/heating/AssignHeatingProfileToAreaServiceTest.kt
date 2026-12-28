package org.agrfesta.sh.api.core.application.usecases.heating

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import io.mockk.verify
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingEvaluationRequester
import org.agrfesta.sh.api.core.application.ports.outbounds.home.HomeStateRefreshPublisher
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileNotFound
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileRepositoryError
import org.agrfesta.sh.api.domain.aHeatingProfile
import org.agrfesta.sh.api.domain.anArea
import org.agrfesta.sh.api.utils.FakeAreaHeatingProfilesRepository
import org.agrfesta.sh.api.utils.FakeAreasRepository
import org.agrfesta.sh.api.utils.FakeHeatingProfilesRepository
import org.junit.jupiter.api.Test
import java.util.UUID

class AssignHeatingProfileToAreaServiceTest {

    private val areasRepository = FakeAreasRepository()
    private val heatingProfilesRepository = FakeHeatingProfilesRepository()
    private val areaHeatingProfilesRepository =
        FakeAreaHeatingProfilesRepository(areasRepository, heatingProfilesRepository)
    private val homeStateRefreshPublisher: HomeStateRefreshPublisher = mockk(relaxUnitFun = true)
    private val heatingEvaluationRequester: HeatingEvaluationRequester = mockk(relaxUnitFun = true)

    private val sut = AssignHeatingProfileToAreaService(
        areaHeatingProfilesRepository,
        homeStateRefreshPublisher,
        heatingEvaluationRequester
    )

    private val livingRoom = anArea(name = "Soggiorno")
    private val frostProtection = aHeatingProfile(name = "Antigelo")

    init {
        areasRepository.givenArea(livingRoom)
        heatingProfilesRepository.givenProfile(frostProtection)
    }

    @Test
    fun `execute() makes the area follow the profile`() {
        // When
        val result = sut.execute(livingRoom.uuid, frostProtection.uuid)

        // Then
        result.shouldBeRight()
        withClue("the area should follow the assigned profile") {
            areaHeatingProfilesRepository.followedProfileId(livingRoom.uuid) shouldBe frostProtection.uuid
        }
    }

    @Test
    fun `execute() requests a heating evaluation and a home state refresh after a successful assignment`() {
        // When
        sut.execute(livingRoom.uuid, frostProtection.uuid).shouldBeRight()

        // Then
        verify(exactly = 1) { heatingEvaluationRequester.request() }
        verify(exactly = 1) { homeStateRefreshPublisher.publish() }
    }

    @Test
    fun `execute() requests no evaluation and no refresh when the assignment cannot be stored`() {
        // Given
        areaHeatingProfilesRepository.givenWriteFails()

        // When
        val result = sut.execute(livingRoom.uuid, frostProtection.uuid)

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileRepositoryError
        verify(exactly = 0) { heatingEvaluationRequester.request() }
        verify(exactly = 0) { homeStateRefreshPublisher.publish() }
    }

    @Test
    fun `execute() requests no evaluation and no refresh when the profile does not exist`() {
        // Given
        val missingProfileId = UUID.randomUUID()

        // When
        val result = sut.execute(livingRoom.uuid, missingProfileId)

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileNotFound(missingProfileId)
        verify(exactly = 0) { heatingEvaluationRequester.request() }
        verify(exactly = 0) { homeStateRefreshPublisher.publish() }
    }
}
