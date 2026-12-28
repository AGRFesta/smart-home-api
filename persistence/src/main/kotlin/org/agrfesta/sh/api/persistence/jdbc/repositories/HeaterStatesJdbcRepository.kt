package org.agrfesta.sh.api.persistence.jdbc.repositories

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
class HeaterStatesJdbcRepository(private val jdbcTemplate: NamedParameterJdbcTemplate) {

    /** Stores the state of [heaterId], in place of the stored one, if any. */
    fun save(heaterId: UUID, isOn: Boolean) {
        val sql = """
            INSERT INTO smart_home.heater_state (device_uuid, is_on)
            VALUES (:heaterId, :isOn)
            ON CONFLICT (device_uuid) DO UPDATE SET is_on = EXCLUDED.is_on
        """.trimIndent()
        jdbcTemplate.update(sql, mapOf("heaterId" to heaterId, "isOn" to isOn))
    }

    fun findAll(): Map<UUID, Boolean> =
        jdbcTemplate.query("SELECT device_uuid, is_on FROM smart_home.heater_state", emptyMap<String, Any>()) { rs, _ ->
            UUID.fromString(rs.getString("device_uuid")) to rs.getBoolean("is_on")
        }.toMap()
}
