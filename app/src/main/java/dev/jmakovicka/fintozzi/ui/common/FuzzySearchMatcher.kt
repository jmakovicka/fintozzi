package dev.jmakovicka.fintozzi.ui.common

import java.text.Normalizer
import kotlin.math.min

/**
 * Accent-insensitive fuzzy search matcher and ranker for picker bottom sheets.
 *
 * Matches in descending priority:
 * 1. Exact normalized match (`"csob"` == `"ČSOB"`)
 * 2. Prefix match (`"cso"` -> `"ČSOB"`)
 * 3. Word-prefix match (`"cso"` -> `"Banka ČSOB"`)
 * 4. Substring match (`"sob"` -> `"ČSOB"`)
 * 5. Multi-word token match (`"banka cso"` -> `"ČSOB Banka"`)
 * 6. Acronym / compact ordered subsequence (`"ps"` -> `"Poštovní spořitelna"`, `"kfl"` -> `"Kaufland"`)
 * 7. Typo-tolerant Damerau-Levenshtein match for queries of 4+ chars (`"csbo"` -> `"ČSOB"`)
 */
object FuzzySearchMatcher {

    private const val COMPACT_SUBSEQUENCE_MIN_RATIO = 0.5
    private const val SINGLE_TYPO_MIN_LENGTH = 4
    private const val DOUBLE_TYPO_MIN_LENGTH = 7

    /**
     * Removes diacritical marks, folds special non-decomposing Latin characters (`ł`, `đ`, `ø`,
     * `ß`, `æ`, `œ`), and converts to lowercase.
     */
    fun normalize(text: String): String {
        if (text.isEmpty()) return ""
        val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
        return buildString(decomposed.length) {
            for (ch in decomposed) {
                when (Character.getType(ch)) {
                    Character.NON_SPACING_MARK.toInt(),
                    Character.COMBINING_SPACING_MARK.toInt(),
                    Character.ENCLOSING_MARK.toInt(),
                    -> continue
                }
                when (ch) {
                    'ł', 'Ł' -> append('l')
                    'đ', 'Đ', 'ð', 'Ð' -> append('d')
                    'ø', 'Ø' -> append('o')
                    'ß', 'ẞ' -> append("ss")
                    'æ', 'Æ' -> append("ae")
                    'œ', 'Œ' -> append("oe")
                    else -> append(ch.lowercaseChar())
                }
            }
        }
    }

    /**
     * Returns a positive match score for [candidate] against [query], or `null` if it does not
     * match. Higher scores indicate closer matches.
     */
    fun score(candidate: String, query: String): Int? {
        val normalizedQuery = normalize(query).trim()
        if (normalizedQuery.isEmpty()) return 0
        return scoreNormalized(normalize(candidate).trim(), normalizedQuery)
    }

    /**
     * Filters [items] matching [query] across one or more text selectors and orders results by
     * match quality (preserving original relative order for ties).
     */
    fun <T> filterAndRank(
        items: List<T>,
        query: String,
        primaryText: (T) -> String?,
        secondaryText: ((T) -> String?)? = null,
    ): List<T> {
        val normalizedQuery = normalize(query).trim()
        if (normalizedQuery.isEmpty()) return items

        val queryTokens = normalizedQuery.split(WHITESPACE_REGEX).filter(String::isNotEmpty)
        val scored = ArrayList<Pair<T, Int>>(items.size)
        for (item in items) {
            val primaryScore = primaryText(item)
                ?.let { scoreNormalized(normalize(it).trim(), normalizedQuery, queryTokens) }
                ?.let { it + PRIMARY_FIELD_BONUS }
            val secondaryScore = secondaryText?.invoke(item)
                ?.let { scoreNormalized(normalize(it).trim(), normalizedQuery, queryTokens) }
            val bestScore = when {
                primaryScore != null && secondaryScore != null -> maxOf(primaryScore, secondaryScore)
                primaryScore != null -> primaryScore
                else -> secondaryScore
            }
            if (bestScore != null) {
                scored.add(item to bestScore)
            }
        }
        return scored
            .sortedByDescending { it.second }
            .map { it.first }
    }

    private fun scoreNormalized(
        target: String,
        query: String,
        queryTokens: List<String> = query.split(WHITESPACE_REGEX).filter(String::isNotEmpty),
    ): Int? {
        if (target.isEmpty()) return null
        if (query.isEmpty()) return 0

        // 1. Exact match
        if (target == query) return 1000

        // 2. Prefix match
        if (target.startsWith(query)) {
            return 900 - (target.length - query.length).coerceAtMost(90)
        }

        val words = splitWords(target)

        // 3. Word-prefix match
        for ((wordIndex, word) in words.withIndex()) {
            if (word.startsWith(query)) {
                return 800 - wordIndex.coerceAtMost(90)
            }
        }

        // 4. Contiguous substring match
        val substringIndex = target.indexOf(query)
        if (substringIndex >= 0) {
            return 700 - substringIndex.coerceAtMost(90)
        }

        // 5. Multi-word token match (every whitespace-separated token must match)
        if (queryTokens.size > 1) {
            var tokenScoreSum = 0
            for (token in queryTokens) {
                val tokenScore = scoreSingleToken(target, words, token) ?: return null
                tokenScoreSum += tokenScore
            }
            val avg = tokenScoreSum / queryTokens.size
            return 550 + (avg / 10).coerceAtMost(95)
        }

        return scoreFuzzySingleToken(target, words, query)
    }

    private fun scoreSingleToken(target: String, words: List<String>, token: String): Int? {
        if (target == token) return 1000
        if (target.startsWith(token)) return 900
        if (words.any { it.startsWith(token) }) return 800
        if (target.contains(token)) return 700
        return scoreFuzzySingleToken(target, words, token)
    }

    private fun scoreFuzzySingleToken(target: String, words: List<String>, token: String): Int? {
        // 6a. Word-initial acronym match (e.g. "ps" -> "Poštovní spořitelna")
        if (token.length >= 2 && words.size >= token.length) {
            val initials = buildString(words.size) { words.forEach { append(it[0]) } }
            if (initials.contains(token)) {
                return 520
            }
        }

        // 6b. Compact ordered subsequence match (e.g. "kfl" -> "Kaufland")
        if (token.length >= 2) {
            val bestSpan = findTightestSubsequenceSpan(target, token)
            if (bestSpan != null) {
                val ratio = token.length.toDouble() / bestSpan.toDouble()
                if (ratio >= COMPACT_SUBSEQUENCE_MIN_RATIO) {
                    return 400 + (ratio * 80).toInt()
                }
            }
        }

        // 7. Typo-tolerant Damerau-Levenshtein match (e.g. "csbo" -> "ČSOB")
        if (token.length >= SINGLE_TYPO_MIN_LENGTH) {
            val maxDist = if (token.length >= DOUBLE_TYPO_MIN_LENGTH) 2 else 1
            val bestDist = bestTypoDistance(target, words, token, maxDist)
            if (bestDist != null) {
                return 300 - bestDist * 80
            }
        }

        return null
    }

    /**
     * Finds the length of the shortest substring of [target] that contains all characters of
     * [query] in order, or `null` if [query] is not a subsequence of [target].
     */
    private fun findTightestSubsequenceSpan(target: String, query: String): Int? {
        if (query.length > target.length) return null
        val firstChar = query[0]
        var bestSpan: Int? = null
        var startIdx = target.indexOf(firstChar)
        while (startIdx >= 0 && startIdx <= target.length - query.length) {
            var ti = startIdx + 1
            var qi = 1
            while (ti < target.length && qi < query.length) {
                if (target[ti] == query[qi]) {
                    qi++
                }
                ti++
            }
            if (qi == query.length) {
                val span = ti - startIdx
                if (bestSpan == null || span < bestSpan) {
                    bestSpan = span
                }
            }
            startIdx = target.indexOf(firstChar, startIdx + 1)
        }
        return bestSpan
    }

    private fun bestTypoDistance(
        target: String,
        words: List<String>,
        query: String,
        maxDist: Int,
    ): Int? {
        var best: Int? = null

        fun consider(candidate: String) {
            if (kotlin.math.abs(candidate.length - query.length) > maxDist) return
            val dist = damerauLevenshtein(query, candidate, maxDist)
            if (dist <= maxDist && (best == null || dist < best!!)) {
                best = dist
            }
        }

        consider(target)
        if (target.length > query.length) {
            consider(target.substring(0, query.length))
            if (target.length >= query.length + 1) {
                consider(target.substring(0, query.length + 1))
            }
        }
        for (word in words) {
            consider(word)
            if (word.length > query.length) {
                consider(word.substring(0, query.length))
                if (word.length >= query.length + 1) {
                    consider(word.substring(0, query.length + 1))
                }
            }
        }
        return best
    }

    /**
     * Optimal string alignment (restricted Damerau-Levenshtein) distance with early bail-out when
     * the distance exceeds [maxDist].
     */
    internal fun damerauLevenshtein(a: String, b: String, maxDist: Int): Int {
        val m = a.length
        val n = b.length
        if (kotlin.math.abs(m - n) > maxDist) return maxDist + 1
        if (m == 0) return n
        if (n == 0) return m

        var prevPrev = IntArray(n + 1)
        var prev = IntArray(n + 1) { it }
        var curr = IntArray(n + 1)

        for (i in 1..m) {
            curr[0] = i
            var rowMin = i
            for (j in 1..n) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var value = min(
                    min(prev[j] + 1, curr[j - 1] + 1),
                    prev[j - 1] + cost,
                )
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    value = min(value, prevPrev[j - 2] + 1)
                }
                curr[j] = value
                if (value < rowMin) rowMin = value
            }
            if (rowMin > maxDist) return maxDist + 1
            val tmp = prevPrev
            prevPrev = prev
            prev = curr
            curr = tmp
        }
        return prev[n]
    }

    private fun splitWords(text: String): List<String> {
        val words = ArrayList<String>()
        var start = -1
        for (i in text.indices) {
            if (text[i].isLetterOrDigit()) {
                if (start == -1) start = i
            } else if (start != -1) {
                words.add(text.substring(start, i))
                start = -1
            }
        }
        if (start != -1) {
            words.add(text.substring(start))
        }
        return words
    }

    private const val PRIMARY_FIELD_BONUS = 150
    private val WHITESPACE_REGEX = Regex("\\s+")
}
