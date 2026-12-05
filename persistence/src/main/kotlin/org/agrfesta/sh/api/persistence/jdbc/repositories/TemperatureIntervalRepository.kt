package org.agrfesta.sh.api.persistence.jdbc.repositories

import org.agrfesta.sh.api.persistence.jdbc.entities.TemperatureIntervalEntity
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.Time
import java.time.DayOfWeek
import java.util.*

@Repository
class TemperatureIntervalRepository(private val jdbcTemplate: NamedParameterJdbcTemplate) {

    fun findAllByArea(areaId: UUID): List<TemperatureIntervalEntity> {
        val sql = "SELECT * FROM smart_home.temperature_interval WHERE area_uuid = :areaId ORDER BY start_time"
        val params = mapOf("areaId" to areaId)
        return jdbcTemplate.query(sql, params) { rs, _ ->
            TemperatureIntervalEntity(
                uuid = UUID.fromString(rs.getString("uuid")),
                areaUuid = UUID.fromString(rs.getString("area_uuid")),
                startTime = rs.getTime("start_time").toLocalTime(),
                endTime = rs.getTime("end_time").toLocalTime(),
                temperature = rs.getBigDecimal("temperature"),
                days = (rs.getArray("days").array as Array<*>).map { DayOfWeek.valueOf(it as String) }.toSet()
            )
        }
    }

    fun save(interval: TemperatureIntervalEntity) {
        val sql = """
            INSERT INTO smart_home.temperature_interval (uuid, area_uuid, start_time, end_time, temperature, days)
            VALUES (:uuid, :areaUuid, :startTime, :endTime, :temperature, string_to_array(:days, ','))
        """.trimIndent()
        val params = mapOf(
            "uuid" to interval.uuid,
            "areaUuid" to interval.areaUuid,
            "startTime" to Time.valueOf(interval.startTime),
            "endTime" to Time.valueOf(interval.endTime),
            "temperature" to interval.temperature,
            "days" to interval.days.joinToString(",") { it.name }
        )
        jdbcTemplate.update(sql, params)
    }
}
