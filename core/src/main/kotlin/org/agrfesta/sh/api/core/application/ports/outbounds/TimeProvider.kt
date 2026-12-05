package org.agrfesta.sh.api.core.application.ports.outbounds

import java.time.Instant
import java.time.LocalDateTime

interface TimeProvider {
    fun now(): Instant

    /** The current date and time in the local time zone of the home. */
    fun currentLocalDateTime(): LocalDateTime
}
