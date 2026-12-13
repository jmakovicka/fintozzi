package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.Entity
import androidx.room3.PrimaryKey
import java.util.Locale
import kotlin.time.Instant

@Entity
data class Payee(
    @PrimaryKey(autoGenerate = true)
    val id: PayeeId = PayeeId(0),
    val title: String?,
    val aliases: String? = null,
    val updateDatetime: Instant? = null,
    val isActive: Boolean = true
)

/**
 * Splits a newline-separated [raw] alias block into trimmed, non-blank,
 * case-insensitively deduplicated aliases while preserving order.
 */
fun parsePayeeAliases(raw: String?): List<String> {
    if (raw.isNullOrBlank()) return emptyList()
    val seen = LinkedHashSet<String>()
    val result = mutableListOf<String>()
    for (line in raw.lineSequence()) {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) continue
        if (seen.add(trimmed.lowercase(Locale.ROOT))) {
            result.add(trimmed)
        }
    }
    return result
}

fun normalizePayeeAliases(raw: String?): String? =
    parsePayeeAliases(raw).takeIf { it.isNotEmpty() }?.joinToString("\n")

fun Payee.aliasList(): List<String> = parsePayeeAliases(aliases)

fun Payee.searchableAliasText(): String? =
    aliasList().takeIf { it.isNotEmpty() }?.joinToString(" ")

fun Payee.formattedAliasesSummary(): String? =
    aliasList().takeIf { it.isNotEmpty() }?.joinToString(", ")
