package org.agrfesta.sh.api.persistence.jdbc.entities

import java.math.BigDecimal
import java.util.UUID

class HeatingProfileEntity(
    val uuid: UUID,
    val name: String,
    val defaultTemperature: BigDecimal
)
