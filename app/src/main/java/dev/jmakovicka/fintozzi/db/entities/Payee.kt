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

/**
 * Combines aliases from [keepPayee] and [mergedPayees], preserving order and deduplicating
 * case-insensitively while omitting entries that match [keepPayee]'s own title.
 *
 * When [includeMergedTitles] is `true`, each merged payee's title is also added as an alias
 * so future notification/receipt imports referencing those merchant names resolve to [keepPayee].
 */
fun mergePayeeAliases(
    keepPayee: Payee,
    mergedPayees: List<Payee>,
    includeMergedTitles: Boolean = true,
): String? {
    val keepTitleKey = keepPayee.title?.trim()?.lowercase(Locale.ROOT)?.takeIf(String::isNotEmpty)
    val seen = LinkedHashSet<String>()
    val result = mutableListOf<String>()

    fun addCandidate(raw: String?) {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return
        val key = trimmed.lowercase(Locale.ROOT)
        if (key == keepTitleKey) return
        if (seen.add(key)) {
            result.add(trimmed)
        }
    }

    keepPayee.aliasList().forEach(::addCandidate)
    for (merged in mergedPayees) {
        if (includeMergedTitles) {
            addCandidate(merged.title)
        }
        merged.aliasList().forEach(::addCandidate)
    }

    return result.takeIf { it.isNotEmpty() }?.joinToString("\n")
}
