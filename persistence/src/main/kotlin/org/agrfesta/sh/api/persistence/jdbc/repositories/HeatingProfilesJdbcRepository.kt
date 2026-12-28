package org.agrfesta.sh.api.persistence.jdbc.repositories

import org.agrfesta.sh.api.persistence.HeatingProfileInUseException
import org.agrfesta.sh.api.persistence.jdbc.entities.HeatingProfileEntity
import org.agrfesta.sh.api.persistence.jdbc.entities.HeatingProfileIntervalEntity
import org.postgresql.util.PSQLException
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.RowMapper
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.Time
import java.time.DayOfWeek
import java.util.UUID

@Repository
class HeatingProfilesJdbcRepository(private val jdbcTemplate: NamedParameterJdbcTemplate) {

    private val profileMapper = RowMapper { rs, _ ->
        HeatingProfileEntity(
            uuid = UUID.fromString(rs.getString("uuid")),
            name = rs.getString("name"),
            defaultTemperature = rs.getBigDecimal("default_temperature")
        )
    }

    private val intervalMapper = RowMapper { rs, _ ->
        HeatingProfileIntervalEntity(
            uuid = UUID.fromString(rs.getString("uuid")),
            profileUuid = UUID.fromString(rs.getString("profile_uuid")),
            startTime = rs.getTime("start_time").toLocalTime(),
            endTime = rs.getTime("end_time").toLocalTime(),
            temperature = rs.getBigDecimal("temperature"),
            days = (rs.getArray("days").array as Array<*>).map { DayOfWeek.valueOf(it as String) }.toSet()
        )
    }

    fun findAllProfiles(): List<HeatingProfileEntity> =
        jdbcTemplate.query("SELECT * FROM smart_home.heating_profile", profileMapper)

    fun findAllIntervals(): List<HeatingProfileIntervalEntity> =
        jdbcTemplate.query("SELECT * FROM smart_home.heating_profile_interval", intervalMapper)

    fun findProfile(profileId: UUID): HeatingProfileEntity? =
        jdbcTemplate.query(
            "SELECT * FROM smart_home.heating_profile WHERE uuid = :profileId",
            mapOf("profileId" to profileId),
            profileMapper
        ).firstOrNull()

    fun findIntervalsOf(profileId: UUID): List<HeatingProfileIntervalEntity> =
        jdbcTemplate.query(
            "SELECT * FROM smart_home.heating_profile_interval WHERE profile_uuid = :profileId",
            mapOf("profileId" to profileId),
            intervalMapper
        )

    /**
     * Inserts [profile] unless a stored profile has the same name, ignoring case. The name conflict raises no
     * SQL error, so it leaves the current transaction usable.
     *
     * @return whether the profile was inserted.
     */
    fun saveProfile(profile: HeatingProfileEntity): Boolean {
        val sql = """
            INSERT INTO smart_home.heating_profile (uuid, name, default_temperature)
            VALUES (:uuid, :name, :defaultTemperature)
            ON CONFLICT (lower(name)) DO NOTHING
        """.trimIndent()
        val params = mapOf(
            "uuid" to profile.uuid,
            "name" to profile.name,
            "defaultTemperature" to profile.defaultTemperature
        )
        return jdbcTemplate.update(sql, params) > 0
    }

    /**
     * Replaces the name and the default temperature of the stored profile that has the id of [profile].
     *
     * @return whether a stored profile has that id.
     */
    fun updateProfile(profile: HeatingProfileEntity): Boolean {
        val sql = """
            UPDATE smart_home.heating_profile
            SET name = :name, default_temperature = :defaultTemperature
            WHERE uuid = :uuid
        """.trimIndent()
        val params = mapOf(
            "uuid" to profile.uuid,
            "name" to profile.name,
            "defaultTemperature" to profile.defaultTemperature
        )
        return jdbcTemplate.update(sql, params) > 0
    }

    /**
     * Deletes the profile [profileId]. The database deletes its intervals with it.
     *
     * @return whether a stored profile has that id.
     * @throws HeatingProfileInUseException when an area follows the profile.
     */
    fun deleteProfile(profileId: UUID): Boolean = try {
        jdbcTemplate.update(
            "DELETE FROM smart_home.heating_profile WHERE uuid = :profileId",
            mapOf("profileId" to profileId)
        ) > 0
    } catch (e: DataIntegrityViolationException) {
        val cause = e.cause as? PSQLException
        throw when (cause?.serverErrorMessage?.constraint) {
            "fk_area_heating_profile_profile" -> HeatingProfileInUseException()
            else -> e
        }
    }

    fun deleteIntervalsOf(profileId: UUID) {
        jdbcTemplate.update(
            "DELETE FROM smart_home.heating_profile_interval WHERE profile_uuid = :profileId",
            mapOf("profileId" to profileId)
        )
    }

    fun saveInterval(interval: HeatingProfileIntervalEntity) {
        val sql = """
            INSERT INTO smart_home.heating_profile_interval
                (uuid, profile_uuid, start_time, end_time, temperature, days)
            VALUES (:uuid, :profileUuid, :startTime, :endTime, :temperature, string_to_array(:days, ','))
        """.trimIndent()
        val params = mapOf(
            "uuid" to interval.uuid,
            "profileUuid" to interval.profileUuid,
            "startTime" to Time.valueOf(interval.startTime),
            "endTime" to Time.valueOf(interval.endTime),
            "temperature" to interval.temperature,
            "days" to interval.days.joinToString(",") { it.name }
        )
        jdbcTemplate.update(sql, params)
    }
}
