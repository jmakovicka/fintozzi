package dev.jmakovicka.fintozzi.data.receipt

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class OcrLineLayoutFormatterTest {

    @Test
    fun `merges horizontally aligned receipt columns and preserves top-to-bottom order`() {
        val boxes = listOf(
            // Deliberately shuffled order to verify sorting
            OcrLineBox(text = "1654,00", left = 360, top = 502, right = 490, bottom = 532),
            OcrLineBox(text = "IKEA Ceska republika, s.r.o.", left = 40, top = 20, right = 480, bottom = 52),
            OcrLineBox(text = "Soucet", left = 40, top = 500, right = 180, bottom = 530),
            OcrLineBox(text = "999,00", left = 370, top = 200, right = 490, bottom = 230),
            OcrLineBox(text = "AKTERSPRING stoj.lam", left = 40, top = 198, right = 340, bottom = 228),
            OcrLineBox(text = "   ", left = 10, top = 300, right = 20, bottom = 320),
        )

        val formatted = OcrLineLayoutFormatter.formatLines(boxes)
        assertEquals(
            "IKEA Ceska republika, s.r.o.\n" +
                "AKTERSPRING stoj.lam  999,00\n" +
                "Soucet  1654,00",
            formatted,
        )
    }

    @Test
    fun `returns empty string when no non-blank lines exist`() {
        assertEquals("", OcrLineLayoutFormatter.formatLines(emptyList()))
        assertEquals(
            "",
            OcrLineLayoutFormatter.formatLines(
                listOf(OcrLineBox("  \t ", left = 0, top = 0, right = 10, bottom = 10)),
            ),
        )
    }
}
