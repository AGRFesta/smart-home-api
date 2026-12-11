package org.agrfesta.sh.api.core.serialization

import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import tools.jackson.core.JsonGenerator
import tools.jackson.core.StreamWriteFeature
import tools.jackson.databind.SerializationContext
import tools.jackson.databind.cfg.DateTimeFeature
import tools.jackson.databind.module.SimpleModule
import tools.jackson.databind.ser.std.StdSerializer
import java.time.Instant

/**
 * Adds the REST JSON format to the `JsonMapper` that Spring Boot configures: an [Instant] as epoch
 * seconds, a `BigDecimal` without exponential notation, any other `java.time` timestamp in
 * milliseconds rather than nanoseconds.
 */
@Configuration
class JacksonConfiguration {

    @Bean
    fun restJsonFormatCustomizer() = JsonMapperBuilderCustomizer { builder ->
        builder.enable(StreamWriteFeature.WRITE_BIGDECIMAL_AS_PLAIN)
        builder.disable(DateTimeFeature.WRITE_DATE_TIMESTAMPS_AS_NANOSECONDS)
        builder.addModule(
            SimpleModule().apply {
                addSerializer(Instant::class.java, InstantSerializer())
            }
        )
    }
}

/**
 * Intentionally truncates sub-second precision to epoch seconds to maintain
 * API consistency with external integrations. Changing this to milliseconds
 * would break existing API contracts — use API versioning for future precision changes.
 */
private class InstantSerializer : StdSerializer<Instant>(Instant::class.java) {
    override fun serialize(value: Instant, gen: JsonGenerator, provider: SerializationContext) {
        gen.writeNumber(value.epochSecond)
    }
}
