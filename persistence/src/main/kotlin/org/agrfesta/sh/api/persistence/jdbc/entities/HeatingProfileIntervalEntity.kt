package org.agrfesta.sh.api.persistence.jdbc.entities

import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.LocalTime
import java.util.UUID

class HeatingProfileIntervalEntity(
    val uuid: UUID,
    val profileUuid: UUID,
    val startTime: LocalTime,
    val endTime: LocalTime,
    val temperature: BigDecimal,
    val days: Set<DayOfWeek>
)
