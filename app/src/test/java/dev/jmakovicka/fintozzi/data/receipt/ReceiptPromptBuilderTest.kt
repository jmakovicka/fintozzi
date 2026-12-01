package dev.jmakovicka.fintozzi.data.receipt

import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ReceiptPromptBuilderTest {

    private val sampleContext = ReceiptPromptContext(
        categoryPaths = listOf("Home > Furniture", "Food > Groceries"),
        recentPayees = listOf("IKEA", "Albert", "Alza"),
        currencyCodes = listOf("CZK", "EUR"),
        today = LocalDate(2026, 10, 10),
    )

    @Test
    fun `builds structured prompt with paired XML delimiters and context`() {
        val prompt = ReceiptPromptBuilder.buildUserPrompt(
            ocrText = "IKEA Ceska republika\nSoucet 1654,00 CZK",
            context = sampleContext,
            includeInstructionsInBody = false,
            includeJsonFormatInstructions = false,
        )

        assertTrue(prompt.contains("<today>2026-10-10</today>"))
        assertTrue(prompt.contains("<currencies>\nCZK, EUR\n</currencies>"))
        assertTrue(prompt.contains("<categories>\nHome > Furniture\nFood > Groceries\n</categories>"))
        assertTrue(prompt.contains("<payees>\nIKEA\nAlbert\nAlza\n</payees>"))
        assertTrue(prompt.contains("<receipt_text>\nIKEA Ceska republika\nSoucet 1654,00 CZK\n</receipt_text>"))
        assertTrue(ReceiptPromptBuilder.wordCount(ReceiptPromptBuilder.SYSTEM_INSTRUCTION) < 150)
    }

    @Test
    fun `trimOcrText preserves header and footer lines when truncating long receipts`() {
        val lines = buildList {
            add("IKEA Ceska republika, s.r.o.")
            repeat(80) { i -> add("Polozka $i  Item description number $i  99,00") }
            add("Mastercard 1654,00 CZK")
            add("Datum 10.10.26 12:35:51")
        }
        val raw = lines.joinToString("\n")
        val trimmed = ReceiptPromptBuilder.trimOcrText(raw, maxChars = 400)

        assertTrue(trimmed.length <= 400)
        assertTrue(trimmed.startsWith("IKEA Ceska republika, s.r.o."))
        assertTrue(trimmed.contains("\n...\n"))
        assertTrue(trimmed.endsWith("Datum 10.10.26 12:35:51"))
    }

    @Test
    fun `shrinkStep progressively reduces payees, OCR text, and categories until minimum budget`() {
        val manyPayees = (1..50).map { "Payee $it" }
        val manyCategories = (1..60).map { "Parent > Child > Category $it" }
        val longOcr = "Line\n".repeat(700)
        var current = longOcr to sampleContext.copy(
            recentPayees = manyPayees,
            categoryPaths = manyCategories,
        )

        current = ReceiptPromptBuilder.shrinkStep(current.first, current.second)!!
        assertEquals(20, current.second.recentPayees.size)

        current = ReceiptPromptBuilder.shrinkStep(current.first, current.second)!!
        assertEquals(10, current.second.recentPayees.size)

        current = ReceiptPromptBuilder.shrinkStep(current.first, current.second)!!
        assertTrue(current.first.length <= 2_500)

        current = ReceiptPromptBuilder.shrinkStep(current.first, current.second)!!
        assertTrue(current.second.recentPayees.isEmpty())

        current = ReceiptPromptBuilder.shrinkStep(current.first, current.second)!!
        assertTrue(current.first.length <= 1_200)

        current = ReceiptPromptBuilder.shrinkStep(current.first, current.second)!!
        assertEquals(40, current.second.categoryPaths.size)

        current = ReceiptPromptBuilder.shrinkStep(current.first, current.second)!!
        assertEquals(20, current.second.categoryPaths.size)

        current = ReceiptPromptBuilder.shrinkStep(current.first, current.second)!!
        assertEquals(10, current.second.categoryPaths.size)

        current = ReceiptPromptBuilder.shrinkStep(current.first, current.second)!!
        assertTrue(current.second.categoryPaths.isEmpty())

        current = ReceiptPromptBuilder.shrinkStep(current.first, current.second)!!
        assertTrue(current.first.length <= 800)

        current = ReceiptPromptBuilder.shrinkStep(current.first, current.second)!!
        assertTrue(current.first.length <= 500)

        assertNull(ReceiptPromptBuilder.shrinkStep(current.first, current.second))
    }

    @Test
    fun `parseJsonFallback handles fenced and plain JSON responses`() {
        val fenced = """
            ```json
            {
              "totalAmount": "1654.00",
              "currencyCode": "CZK",
              "date": "2026-10-10",
              "time": "12:35",
              "matchedPayee": "IKEA",
              "merchantName": "IKEA Ceska republika",
              "matchedCategory": "Home > Furniture",
              "isExpense": true,
              "note": "Lamp, cushion covers, plants"
            }
            ```
        """.trimIndent()

        val parsed = ReceiptPromptBuilder.parseJsonFallback(fenced)
        assertNotNull(parsed)
        assertEquals("1654.00", parsed!!.totalAmount)
        assertEquals("CZK", parsed.currencyCode)
        assertEquals("2026-10-10", parsed.date)
        assertEquals("12:35", parsed.time)
        assertEquals("IKEA", parsed.matchedPayee)
        assertEquals("Home > Furniture", parsed.matchedCategory)
        assertTrue(parsed.isExpense)

        assertNull(ReceiptPromptBuilder.parseJsonFallback("no json here"))
    }
}
