package dev.jmakovicka.fintozzi.data.receipt

/**
 * Parses Gemini Nano base model identifiers returned by ML Kit Prompt API's
 * `GenerativeModel.getBaseModelName()` (for example `"nano-v2"`, `"nano-v3"`, `"nano-v4"`,
 * `"gemini-nano-v3"`).
 */
object GeminiNanoVersionParser {

    const val MIN_SUPPORTED_NANO_VERSION: Int = 3

    private val NANO_VERSION_REGEX = Regex(
        pattern = """(?:^|[^a-z0-9])nano[-_.\s]?v?(\d+)(?:[^0-9]|$)""",
        option = RegexOption.IGNORE_CASE,
    )

    /**
     * Extracts the major Gemini Nano version number from [baseModelName], or returns `null` if
     * [baseModelName] does not contain a recognizable Nano version token.
     */
    fun parseMajorVersion(baseModelName: String?): Int? {
        if (baseModelName.isNullOrBlank()) return null
        val match = NANO_VERSION_REGEX.find(baseModelName.trim()) ?: return null
        return match.groupValues[1].toIntOrNull()
    }

    /**
     * Returns `true` if [baseModelName] explicitly identifies Gemini Nano version
     * [MIN_SUPPORTED_NANO_VERSION] or higher.
     */
    fun isAtLeastNano3(baseModelName: String?): Boolean {
        val major = parseMajorVersion(baseModelName) ?: return false
        return major >= MIN_SUPPORTED_NANO_VERSION
    }
}
