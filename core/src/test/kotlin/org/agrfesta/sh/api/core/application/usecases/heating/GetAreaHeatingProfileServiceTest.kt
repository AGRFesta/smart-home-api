package org.agrfesta.sh.api.core.application.usecases.heating

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import org.agrfesta.sh.api.core.domain.failures.AreaHeatingProfileRetrievalStorageFailure
import org.agrfesta.sh.api.core.domain.failures.AreaNotFound
import org.agrfesta.sh.api.domain.aHeatingProfile
import org.agrfesta.sh.api.domain.anArea
import org.agrfesta.sh.api.utils.FakeAreaHeatingProfilesRepository
import org.agrfesta.sh.api.utils.FakeAreasRepository
import org.agrfesta.sh.api.utils.FakeHeatingProfilesRepository
import org.junit.jupiter.api.Test
import java.util.UUID

class GetAreaHeatingProfileServiceTest {

    private val areasRepository = FakeAreasRepository()
    private val heatingProfilesRepository = FakeHeatingProfilesRepository()
    private val areaHeatingProfilesRepository =
        FakeAreaHeatingProfilesRepository(areasRepository, heatingProfilesRepository)

    private val sut = GetAreaHeatingProfileService(areasRepository, areaHeatingProfilesRepository)

    private val study = anArea(name = "Studio")

    @Test
    fun `execute() returns the id of the profile the area follows`() {
        // Given
        areasRepository.givenArea(study)
        val frostProtection = aHeatingProfile(name = "Antigelo")
        heatingProfilesRepository.givenProfile(frostProtection)
        areaHeatingProfilesRepository.givenFollows(study.uuid, frostProtection.uuid)

        // When
        val result = sut.execute(study.uuid)

        // Then
        withClue("the id should be the one of the followed profile") {
            result.shouldBeRight() shouldBe frostProtection.uuid
        }
    }

    @Test
    fun `execute() returns null when the area follows no profile`() {
        // Given
        areasRepository.givenArea(study)

        // When
        val result = sut.execute(study.uuid)

        // Then
        withClue("an area without a profile should have no profile id") { result.shouldBeRight() shouldBe null }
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
    fun `execute() returns AreaHeatingProfileRetrievalStorageFailure when the area cannot be read`() {
        // Given
        areasRepository.givenArea(study)
        areasRepository.givenReadFails()

        // When
        val result = sut.execute(study.uuid)

        // Then
        result.shouldBeLeft() shouldBe AreaHeatingProfileRetrievalStorageFailure
    }

    @Test
    fun `execute() returns AreaHeatingProfileRetrievalStorageFailure when the followed profile cannot be read`() {
        // Given
        areasRepository.givenArea(study)
        areaHeatingProfilesRepository.givenReadFails()

        // When
        val result = sut.execute(study.uuid)

        // Then
        result.shouldBeLeft() shouldBe AreaHeatingProfileRetrievalStorageFailure
    }
}
