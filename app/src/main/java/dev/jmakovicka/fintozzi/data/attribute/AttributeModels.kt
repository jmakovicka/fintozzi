package dev.jmakovicka.fintozzi.data.attribute

import dev.jmakovicka.fintozzi.db.entities.Attribute
import dev.jmakovicka.fintozzi.db.entities.AttributeType

/**
 * Pure-Kotlin parsing, normalization, and display helpers for [Attribute] values.
 *
 * Mirrors Financisto's storage conventions (`;` delimiter for list values and custom checkbox
 * checked/unchecked labels; `"true"` / `"false"` for checkbox default values).
 */
object AttributeValueCodec {
    const val MAX_TITLE_LENGTH: Int = 256
    const val VALUE_DELIMITER: Char = ';'

    /**
     * Splits a semicolon-delimited [raw] string into trimmed, non-empty list options.
     */
    fun parseListOptions(raw: String?): List<String> =
        raw
            ?.split(VALUE_DELIMITER)
            ?.map(String::trim)
            ?.filter(String::isNotEmpty)
            .orEmpty()

    /**
     * Normalizes semicolon-delimited list options for persistence, or returns `null` if none exist.
     */
    fun normalizeListValues(raw: String?): String? =
        parseListOptions(raw)
            .takeIf(List<String>::isNotEmpty)
            ?.joinToString(VALUE_DELIMITER.toString())

    /**
     * Joins trimmed, non-empty list [options] with [VALUE_DELIMITER] (stripping embedded
     * delimiters), or returns `null` if no non-empty options remain.
     */
    fun encodeListOptions(options: List<String>): String? =
        options
            .map { sanitizeListOption(it) }
            .filter(String::isNotEmpty)
            .takeIf(List<String>::isNotEmpty)
            ?.joinToString(VALUE_DELIMITER.toString())

    /**
     * Removes [VALUE_DELIMITER] characters from a single list option and trims whitespace.
     */
    fun sanitizeListOption(value: String): String =
        value.replace(VALUE_DELIMITER.toString(), "").trim()

    /**
     * Splits a checkbox attribute's `listValues` into `(checkedLabel, uncheckedLabel)`.
     */
    fun parseCheckboxLabels(raw: String?): Pair<String, String> {
        if (raw.isNullOrBlank()) return "" to ""
        val parts = raw.split(VALUE_DELIMITER).map(String::trim)
        val checkedLabel = parts.getOrNull(0).orEmpty()
        val uncheckedLabel = parts.getOrNull(1).orEmpty()
        return checkedLabel to uncheckedLabel
    }

    /**
     * Returns `true` when only one of [checkedLabel] or [uncheckedLabel] is filled.
     * Both must be provided to override the default Yes / No labels, or both left blank.
     */
    fun isCheckboxLabelsPartiallyFilled(
        checkedLabel: String,
        uncheckedLabel: String,
    ): Boolean = checkedLabel.isBlank() != uncheckedLabel.isBlank()

    /**
     * Encodes custom checkbox labels into `"checked;unchecked"`, or `null` unless both are non-blank.
     */
    fun encodeCheckboxLabels(
        checkedLabel: String,
        uncheckedLabel: String,
    ): String? {
        val c = checkedLabel.trim().replace(VALUE_DELIMITER.toString(), "")
        val u = uncheckedLabel.trim().replace(VALUE_DELIMITER.toString(), "")
        return if (c.isNotEmpty() && u.isNotEmpty()) "$c$VALUE_DELIMITER$u" else null
    }

    /**
     * Parses a stored checkbox default value (`"true"` / `"1"` -> `true`, everything else -> `false`).
     */
    fun parseCheckboxDefault(raw: String?): Boolean {
        val trimmed = raw?.trim() ?: return false
        return trimmed.equals("true", ignoreCase = true) || trimmed == "1"
    }

    /**
     * Formats an attribute's default value for display in list rows and detail sheets.
     *
     * For [AttributeType.CHECKBOX], returns the custom checked/unchecked label from
     * [Attribute.listValues] when both labels are defined, otherwise [yesLabel] / [noLabel].
     */
    fun formatDefaultValueForDisplay(
        attribute: Attribute,
        yesLabel: String,
        noLabel: String,
    ): String? = when (attribute.type) {
        AttributeType.CHECKBOX -> {
            val checked = parseCheckboxDefault(attribute.defaultValue)
            val (customYes, customNo) = parseCheckboxLabels(attribute.listValues)
            if (customYes.isNotEmpty() && customNo.isNotEmpty()) {
                if (checked) customYes else customNo
            } else {
                if (checked) yesLabel else noLabel
            }
        }
        AttributeType.TEXT,
        AttributeType.NUMBER,
        AttributeType.LIST,
        -> attribute.defaultValue?.trim()?.takeIf(String::isNotEmpty)
    }
}

data class AttributeEditableFields(
    val title: String,
    val type: AttributeType,
    val listValues: String?,
    val defaultValue: String?,
) {
    fun normalized(): AttributeEditableFields {
        val cleanTitle = title.trim().take(AttributeValueCodec.MAX_TITLE_LENGTH)
        return when (type) {
            AttributeType.TEXT,
            AttributeType.NUMBER,
            -> AttributeEditableFields(
                title = cleanTitle,
                type = type,
                listValues = null,
                defaultValue = defaultValue?.trim()?.takeIf(String::isNotEmpty),
            )
            AttributeType.LIST -> AttributeEditableFields(
                title = cleanTitle,
                type = type,
                listValues = AttributeValueCodec.normalizeListValues(listValues),
                defaultValue = defaultValue?.trim()?.takeIf(String::isNotEmpty),
            )
            AttributeType.CHECKBOX -> {
                val (checkedLabel, uncheckedLabel) = AttributeValueCodec.parseCheckboxLabels(listValues)
                AttributeEditableFields(
                    title = cleanTitle,
                    type = type,
                    listValues = AttributeValueCodec.encodeCheckboxLabels(checkedLabel, uncheckedLabel),
                    defaultValue = AttributeValueCodec.parseCheckboxDefault(defaultValue).toString(),
                )
            }
        }
    }
}
