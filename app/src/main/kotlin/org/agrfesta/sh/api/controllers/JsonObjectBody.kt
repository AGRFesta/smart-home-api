package org.agrfesta.sh.api.controllers

import tools.jackson.core.JacksonException
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper

/** Reads [body] as a JSON object, or returns `null` when it is not JSON or is another kind of value. */
internal fun ObjectMapper.readJsonObject(body: String): JsonNode? = try {
    readTree(body)?.takeIf { it.isObject }
} catch (_: JacksonException) {
    null
}
