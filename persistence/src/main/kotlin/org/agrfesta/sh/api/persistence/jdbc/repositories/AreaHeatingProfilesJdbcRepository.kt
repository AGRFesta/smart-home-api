package org.agrfesta.sh.api.persistence.jdbc.repositories

import org.agrfesta.sh.api.persistence.AreaNotFoundException
import org.agrfesta.sh.api.persistence.HeatingProfileNotFoundException
import org.postgresql.util.PSQLException
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
class AreaHeatingProfilesJdbcRepository(private val jdbcTemplate: NamedParameterJdbcTemplate) {

    fun findProfileIdOf(areaId: UUID): UUID? =
        jdbcTemplate.query(
            "SELECT profile_uuid FROM smart_home.area_heating_profile WHERE area_uuid = :areaId",
            mapOf("areaId" to areaId)
        ) { rs, _ -> UUID.fromString(rs.getString("profile_uuid")) }.firstOrNull()

    fun findNamesOfAreasFollowing(profileId: UUID): List<String> {
        val sql = """
            SELECT a.name
            FROM smart_home.area_heating_profile ahp
            JOIN smart_home.area a ON a.uuid = ahp.area_uuid
            WHERE ahp.profile_uuid = :profileId
        """.trimIndent()
        return jdbcTemplate.query(sql, mapOf("profileId" to profileId)) { rs, _ -> rs.getString("name") }
    }

    fun delete(areaId: UUID) {
        jdbcTemplate.update(
            "DELETE FROM smart_home.area_heating_profile WHERE area_uuid = :areaId",
            mapOf("areaId" to areaId)
        )
    }

    /** Stores [profileId] as the profile of [areaId], in place of the stored one, if any. */
    fun save(areaId: UUID, profileId: UUID) {
        val sql = """
            INSERT INTO smart_home.area_heating_profile (area_uuid, profile_uuid)
            VALUES (:areaId, :profileId)
            ON CONFLICT (area_uuid) DO UPDATE SET profile_uuid = EXCLUDED.profile_uuid
        """.trimIndent()
        try {
            jdbcTemplate.update(sql, mapOf("areaId" to areaId, "profileId" to profileId))
        } catch (e: DataIntegrityViolationException) {
            val cause = e.cause as? PSQLException
            throw when (cause?.serverErrorMessage?.constraint) {
                "fk_area_heating_profile_area" -> AreaNotFoundException()
                "fk_area_heating_profile_profile" -> HeatingProfileNotFoundException()
                else -> e
            }
        }
    }
}
