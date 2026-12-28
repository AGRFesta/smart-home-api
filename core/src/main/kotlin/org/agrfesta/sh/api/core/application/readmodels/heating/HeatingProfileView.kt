package org.agrfesta.sh.api.core.application.readmodels.heating

import org.agrfesta.sh.api.core.application.readmodels.areas.HeatingScheduleView
import org.agrfesta.sh.api.core.domain.heating.HeatingProfile
import org.agrfesta.sh.api.core.domain.heating.HeatingProfileName
import java.util.UUID

/** A heating profile with its [schedule] in the order of [HeatingScheduleView.from]. */
data class HeatingProfileView(
    val uuid: UUID,
    val name: HeatingProfileName,
    val schedule: HeatingScheduleView
) {
    companion object {
        fun from(profile: HeatingProfile) = HeatingProfileView(
            uuid = profile.uuid,
            name = profile.name,
            schedule = HeatingScheduleView.from(profile.defaultTemperature, profile.intervals)
        )
    }
}
