package dev.jmakovicka.fintozzi.ui.common

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class FuzzySearchMatcherTest {

    @Test
    fun `normalize strips accents and folds special Latin characters`() {
        assertEquals("csob", FuzzySearchMatcher.normalize("ČSOB"))
        assertEquals("reznictvi u zabky", FuzzySearchMatcher.normalize("Řeznictví u Žabky"))
        assertEquals("lodz", FuzzySearchMatcher.normalize("Łódź"))
        assertEquals("strasse", FuzzySearchMatcher.normalize("Straße"))
        assertEquals("cafe", FuzzySearchMatcher.normalize("Café"))
    }

    @Test
    fun `matches accent-insensitive prefixes and substrings`() {
        assertNotNull(FuzzySearchMatcher.score("ČSOB", "CSO"))
        assertNotNull(FuzzySearchMatcher.score("ČSOB", "csob"))
        assertNotNull(FuzzySearchMatcher.score("Česká spořitelna", "ceska"))
        assertNotNull(FuzzySearchMatcher.score("Česká spořitelna", "spor"))
        assertNotNull(FuzzySearchMatcher.score("Řeznictví", "rezn"))
    }

    @Test
    fun `matches multi-word queries regardless of word order`() {
        assertNotNull(FuzzySearchMatcher.score("ČSOB Poštovní spořitelna", "sporitelna cso"))
        assertNull(FuzzySearchMatcher.score("ČSOB Poštovní spořitelna", "cso albert"))
    }

    @Test
    fun `matches acronyms and compact subsequences while rejecting noisy sparse matches`() {
        assertNotNull(FuzzySearchMatcher.score("Poštovní spořitelna", "ps"))
        assertNotNull(FuzzySearchMatcher.score("Kaufland", "kfl"))
        assertNotNull(FuzzySearchMatcher.score("Praha", "prha"))

        // Sparse unrelated match should be rejected
        assertNull(FuzzySearchMatcher.score("Car Insurance Policy", "cso"))
    }

    @Test
    fun `matches single transposition or typo for queries of 4 or more characters`() {
        assertNotNull(FuzzySearchMatcher.score("ČSOB", "csbo"))
        assertNotNull(FuzzySearchMatcher.score("Kaufland", "kaufalnd"))
        assertNotNull(FuzzySearchMatcher.score("Tesco Express", "tesoc"))

        // Unrelated words should still not match
        assertNull(FuzzySearchMatcher.score("Albert", "csbo"))
    }

    @Test
    fun `filterAndRank orders closer matches above weaker fuzzy matches`() {
        val items = listOf(
            "Kancelářské potřeby" to null,
            "Banka ČSOB" to null,
            "ČSOB" to null,
            "Česká spořitelna" to "ČSOB partner",
            "Albert" to null,
        )

        val ranked = FuzzySearchMatcher.filterAndRank(
            items = items,
            query = "CSO",
            primaryText = { it.first },
            secondaryText = { it.second },
        ).map { it.first }

        assertEquals(
            listOf("ČSOB", "Banka ČSOB", "Česká spořitelna"),
            ranked,
        )
    }

    @Test
    fun `blank query preserves original order untouched`() {
        val items = listOf("Zebra", "Alpha", "ČSOB")
        assertEquals(
            items,
            FuzzySearchMatcher.filterAndRank(items, "   ", primaryText = { it }),
        )
    }
}
