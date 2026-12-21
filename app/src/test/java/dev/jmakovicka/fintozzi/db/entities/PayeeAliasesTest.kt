package dev.jmakovicka.fintozzi.db.entities

import dev.jmakovicka.fintozzi.data.repository.PayeeRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class PayeeAliasesTest {

    @Test
    fun `parsePayeeAliases trims drops blanks and deduplicates case-insensitively`() {
        val raw = "  ALBERT #12 \r\n\n  albert #12\nAlbert Online \n   \nALBERT HYPERMARKET"
        assertEquals(
            listOf("ALBERT #12", "Albert Online", "ALBERT HYPERMARKET"),
            parsePayeeAliases(raw),
        )
        assertEquals(
            "ALBERT #12\nAlbert Online\nALBERT HYPERMARKET",
            normalizePayeeAliases(raw),
        )
    }

    @Test
    fun `normalizePayeeAliases returns null for null or blank input`() {
        assertNull(normalizePayeeAliases(null))
        assertNull(normalizePayeeAliases(""))
        assertNull(normalizePayeeAliases("   \n\t\r\n  "))
    }

    @Test
    fun `matchPayeeByTitleOrAlias prefers title match over alias match and active over inactive`() {
        val inactiveTitleMatch = Payee(id = PayeeId(1), title = "Acme", isActive = false)
        val activeAliasMatch = Payee(
            id = PayeeId(2),
            title = "Supermarket",
            aliases = "ACME\nSMKT #1",
            isActive = true,
        )
        val activeTitleMatch = Payee(id = PayeeId(3), title = "Acme", isActive = true)

        assertEquals(
            activeTitleMatch,
            PayeeRepository.matchPayeeByTitleOrAlias(
                "acme",
                listOf(inactiveTitleMatch, activeAliasMatch, activeTitleMatch),
            ),
        )
        assertEquals(
            activeAliasMatch,
            PayeeRepository.matchPayeeByTitleOrAlias(
                "  smkt #1 ",
                listOf(inactiveTitleMatch, activeAliasMatch, activeTitleMatch),
            ),
        )
        assertNull(
            PayeeRepository.matchPayeeByTitleOrAlias(
                "Unknown Merchant",
                listOf(inactiveTitleMatch, activeAliasMatch, activeTitleMatch),
            ),
        )
    }

    @Test
    fun `mergePayeeAliases combines aliases and merged titles deduplicating case-insensitively`() {
        val keep = Payee(
            id = PayeeId(1),
            title = "Albert",
            aliases = "ALBERT CZ\nAlbert Shop",
        )
        val merged1 = Payee(
            id = PayeeId(2),
            title = "ALBERT #42",
            aliases = "albert cz\nAHOLD CR",
        )
        val merged2 = Payee(
            id = PayeeId(3),
            title = "albert",
            aliases = "Albert Online\nahold cr",
        )

        assertEquals(
            "ALBERT CZ\nAlbert Shop\nALBERT #42\nAHOLD CR\nAlbert Online",
            mergePayeeAliases(keep, listOf(merged1, merged2), includeMergedTitles = true),
        )
        assertEquals(
            "ALBERT CZ\nAlbert Shop\nAHOLD CR\nAlbert Online",
            mergePayeeAliases(keep, listOf(merged1, merged2), includeMergedTitles = false),
        )
    }

    @Test
    fun `mergePayeeAliases returns null when no aliases remain`() {
        val keep = Payee(id = PayeeId(1), title = "Albert", aliases = null)
        val merged = Payee(id = PayeeId(2), title = "  albert  ", aliases = "   ")

        assertNull(mergePayeeAliases(keep, listOf(merged), includeMergedTitles = true))
        assertNull(mergePayeeAliases(keep, listOf(merged), includeMergedTitles = false))
    }
}
