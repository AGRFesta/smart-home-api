package org.agrfesta.sh.api.persistence.jdbc.adapters

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.mockk.every
import org.agrfesta.sh.api.core.application.ports.outbounds.areas.AreasRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.AreaHeatingProfilesRepository
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingProfilesRepository
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileRepositoryError
import org.agrfesta.sh.api.domain.aHeatingProfile
import org.agrfesta.sh.api.domain.anArea
import org.agrfesta.sh.api.utils.AreaHeatingProfilesRepositoryContract
import org.agrfesta.test.mothers.aRandomUniqueString
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataAccessException
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

class AreaHeatingProfilesJdbcAdapterTest : AbstractJdbcAdapterTest() {

    @Autowired private lateinit var sut: AreaHeatingProfilesJdbcAdapter
    @Autowired private lateinit var areasAdapter: AreasJdbcAdapter
    @Autowired private lateinit var profilesAdapter: HeatingProfilesJdbcAdapter
    @Autowired private lateinit var jdbcTemplate: NamedParameterJdbcTemplate

    @BeforeEach
    fun stubAreaCreationInstant() {
        every { timeProvider.now() } returns Instant.now()
    }

    /** Without a test transaction: a foreign key violation would abort it, and no later read could run. */
    @Nested
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    inner class Contract : AreaHeatingProfilesRepositoryContract() {
        override val sut: AreaHeatingProfilesRepository get() = this@AreaHeatingProfilesJdbcAdapterTest.sut
        override val areas: AreasRepository get() = areasAdapter
        override val profiles: HeatingProfilesRepository get() = profilesAdapter
    }

    // assign()

    @Test
    fun `assign() Returns HeatingProfileRepositoryError on a database error`() {
        // Given
        every { areaHeatingProfilesRepo.save(any(), any()) } throws object : DataAccessException("db error") {}

        // When
        val result = sut.assign(UUID.randomUUID(), UUID.randomUUID())

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileRepositoryError
    }

    // findProfileOf()

    @Test
    fun `findProfileOf() Returns HeatingProfileRepositoryError on a database error`() {
        // Given
        every { areaHeatingProfilesRepo.findProfileIdOf(any()) } throws object : DataAccessException("db error") {}

        // When
        val result = sut.findProfileOf(UUID.randomUUID())

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileRepositoryError
    }

    @Test
    fun `findProfileOf() Returns HeatingProfileRepositoryError when a stored temperature is outside the limits`() {
        // Given
        val area = anArea(name = aRandomUniqueString()).also { areasAdapter.save(it).shouldBeRight() }
        val tooColdProfileId = UUID.randomUUID()
        jdbcTemplate.update(
            """
            INSERT INTO smart_home.heating_profile (uuid, name, default_temperature)
            VALUES (:uuid, 'Too cold', 4.0)
            """.trimIndent(),
            mapOf("uuid" to tooColdProfileId)
        )
        sut.assign(area.uuid, tooColdProfileId).shouldBeRight()

        // When
        val result = sut.findProfileOf(area.uuid)

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileRepositoryError
    }

    // findNamesOfAreasFollowing()

    @Test
    fun `findNamesOfAreasFollowing() Returns HeatingProfileRepositoryError on a database error`() {
        // Given
        every { areaHeatingProfilesRepo.findNamesOfAreasFollowing(any()) } throws
            object : DataAccessException("db error") {}

        // When
        val result = sut.findNamesOfAreasFollowing(UUID.randomUUID())

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileRepositoryError
    }

    // remove()

    @Test
    fun `remove() Returns HeatingProfileRepositoryError on a database error`() {
        // Given
        every { areaHeatingProfilesRepo.delete(any()) } throws object : DataAccessException("db error") {}

        // When
        val result = sut.remove(UUID.randomUUID())

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileRepositoryError
    }

    // Deletion of an area

    @Test
    fun `Deleting an area deletes its assignment and keeps the profile`() {
        // Given
        val area = anArea(name = aRandomUniqueString()).also { areasAdapter.save(it).shouldBeRight() }
        val profile = aHeatingProfile().also { profilesAdapter.create(it).shouldBeRight() }
        sut.assign(area.uuid, profile.uuid).shouldBeRight()

        // When
        areasAdapter.deleteAreaById(area.uuid).shouldBeRight()

        // Then
        withClue("the assignment of the deleted area should be gone") {
            areaHeatingProfilesRepo.findProfileIdOf(area.uuid) shouldBe null
        }
        withClue("the profile should still exist") {
            profilesAdapter.findAll().shouldBeRight() shouldBe listOf(profile)
        }
    }
}
