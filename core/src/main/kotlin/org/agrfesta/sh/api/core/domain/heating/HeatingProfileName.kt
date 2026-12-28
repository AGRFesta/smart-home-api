package org.agrfesta.sh.api.core.domain.heating

/**
 * The name of a [HeatingProfile]: not blank, at most 100 characters, without surrounding spaces and
 * without control characters.
 */
@JvmInline
value class HeatingProfileName private constructor(val value: String) {

    init {
        require(value.isNotBlank()) { "The name of a heating profile must not be blank" }
        require(value.length <= MAX_LENGTH) { "The name of a heating profile must not exceed $MAX_LENGTH characters" }
        require(value.none { it.isISOControl() }) {
            "The name of a heating profile must not contain control characters"
        }
    }

    companion object {
        private const val MAX_LENGTH = 100

        /**
         * Builds the name from [raw] without its surrounding spaces.
         *
         * @throws IllegalArgumentException when the name breaks one of the rules of [HeatingProfileName].
         */
        fun of(raw: String): HeatingProfileName = HeatingProfileName(raw.trim())
    }
}
