package org.agrfesta.sh.api.persistence.jdbc.adapters

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.mockk.every
import org.agrfesta.sh.api.core.application.ports.outbounds.heating.HeatingProfilesRepository
import org.agrfesta.sh.api.core.domain.failures.HeatingProfileRepositoryError
import org.agrfesta.sh.api.domain.aHeatingProfile
import org.agrfesta.sh.api.domain.aTemperatureInterval
import org.agrfesta.sh.api.utils.HeatingProfilesRepositoryContract
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataAccessException
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

class HeatingProfilesJdbcAdapterTest : AbstractJdbcAdapterTest() {

    @Autowired private lateinit var sut: HeatingProfilesJdbcAdapter
    @Autowired private lateinit var jdbcTemplate: NamedParameterJdbcTemplate

    @Nested
    inner class Contract : HeatingProfilesRepositoryContract() {
        override val sut: HeatingProfilesRepository get() = this@HeatingProfilesJdbcAdapterTest.sut
    }

    // create()

    @Test
    fun `create() Returns HeatingProfileRepositoryError on a database error`() {
        // Given
        every { heatingProfilesRepo.saveProfile(any()) } throws object : DataAccessException("db error") {}

        // When
        val result = sut.create(aHeatingProfile())

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileRepositoryError
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun `create() Stores no profile when saving an interval fails`() {
        // Given
        every { heatingProfilesRepo.saveInterval(any()) } throws object : DataAccessException("db error") {}

        // When
        val result = sut.create(aHeatingProfile(intervals = setOf(aTemperatureInterval())))

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileRepositoryError
        withClue("a failed creation should leave no profile stored") {
            sut.findAll().shouldBeRight().shouldBeEmpty()
        }
    }

    // update()

    @Test
    fun `update() Returns HeatingProfileRepositoryError on a database error`() {
        // Given
        every { heatingProfilesRepo.updateProfile(any()) } throws object : DataAccessException("db error") {}

        // When
        val result = sut.update(aHeatingProfile())

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileRepositoryError
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun `update() Leaves the profile as it was when saving an interval fails`() {
        // Given
        val work = aHeatingProfile(name = "Lavoro", intervals = setOf(aTemperatureInterval()))
        sut.create(work).shouldBeRight()
        every { heatingProfilesRepo.saveInterval(any()) } throws object : DataAccessException("db error") {}

        // When
        val result = sut.update(
            aHeatingProfile(uuid = work.uuid, name = "Ufficio", intervals = setOf(aTemperatureInterval()))
        )

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileRepositoryError
        withClue("a failed update should leave the stored profile as it was, intervals included") {
            sut.findAll().shouldBeRight() shouldContainExactly listOf(work)
        }
    }

    // delete()

    @Test
    fun `delete() Returns HeatingProfileRepositoryError on a database error`() {
        // Given
        every { heatingProfilesRepo.deleteProfile(any()) } throws object : DataAccessException("db error") {}

        // When
        val result = sut.delete(UUID.randomUUID())

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileRepositoryError
    }

    @Test
    fun `delete() Returns HeatingProfileRepositoryError when a row other than an area requires the profile`() {
        // Given
        val profile = aHeatingProfile().also { sut.create(it).shouldBeRight() }
        // The rollback of the test transaction drops the table.
        jdbcTemplate.jdbcTemplate.execute(
            """
            CREATE TABLE smart_home.other_profile_reference (
                profile_uuid UUID REFERENCES smart_home.heating_profile (uuid)
            )
            """.trimIndent()
        )
        jdbcTemplate.update(
            "INSERT INTO smart_home.other_profile_reference (profile_uuid) VALUES (:profileId)",
            mapOf("profileId" to profile.uuid)
        )

        // When
        val result = sut.delete(profile.uuid)

        // Then
        withClue("only an area that follows the profile should make it in use") {
            result.shouldBeLeft() shouldBe HeatingProfileRepositoryError
        }
    }

    // findAll()

    @Test
    fun `findAll() Returns HeatingProfileRepositoryError on a database error`() {
        // Given
        every { heatingProfilesRepo.findAllProfiles() } throws object : DataAccessException("db error") {}

        // When
        val result = sut.findAll()

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileRepositoryError
    }

    @Test
    fun `findAll() Returns HeatingProfileRepositoryError when a stored temperature is outside the limits`() {
        // Given
        sut.create(aHeatingProfile()).shouldBeRight()
        jdbcTemplate.update(
            """
            INSERT INTO smart_home.heating_profile (uuid, name, default_temperature)
            VALUES (:uuid, 'Too cold', 4.0)
            """.trimIndent(),
            mapOf("uuid" to UUID.randomUUID())
        )

        // When
        val result = sut.findAll()

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileRepositoryError
    }

    @Test
    fun `findAll() Returns HeatingProfileRepositoryError when a stored interval has equal times`() {
        // Given
        val profile = aHeatingProfile().also { sut.create(it).shouldBeRight() }
        jdbcTemplate.update(
            """
            INSERT INTO smart_home.heating_profile_interval
                (uuid, profile_uuid, start_time, end_time, temperature, days)
            VALUES (:uuid, :profileUuid, '07:00', '07:00', 17.0, ARRAY['MONDAY'])
            """.trimIndent(),
            mapOf("uuid" to UUID.randomUUID(), "profileUuid" to profile.uuid)
        )

        // When
        val result = sut.findAll()

        // Then
        result.shouldBeLeft() shouldBe HeatingProfileRepositoryError
    }
}
