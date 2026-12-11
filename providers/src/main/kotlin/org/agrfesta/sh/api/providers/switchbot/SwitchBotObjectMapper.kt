package org.agrfesta.sh.api.providers.switchbot

import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper

/** Reads the SwitchBot API responses; a field that the models do not declare is ignored. */
internal val SWITCHBOT_OBJECT_MAPPER = jacksonObjectMapper().apply {
    configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
}
