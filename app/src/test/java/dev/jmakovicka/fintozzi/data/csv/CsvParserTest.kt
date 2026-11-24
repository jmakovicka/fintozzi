package dev.jmakovicka.fintozzi.data.csv

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.io.StringWriter

class CsvParserTest {

    @Test
    fun `parses quoted fields with commas, escaped quotes, and embedded newlines`() {
        val csv = "name,note,amount\n" +
            "\"Acme, Inc.\",\"He said \"\"hello\"\"\",\"line1\nline2\"\n" +
            "Simple,plain,42"

        val table = CsvParser.parseWithHeader(csv)
        assertEquals(listOf("name", "note", "amount"), table.headers)
        assertEquals(2, table.rows.size)

        assertEquals("Acme, Inc.", table.rows[0]["name"])
        assertEquals("He said \"hello\"", table.rows[0]["note"])
        assertEquals("line1\nline2", table.rows[0]["amount"])

        assertEquals("Simple", table.rows[1]["name"])
        assertEquals("plain", table.rows[1]["note"])
        assertEquals("42", table.rows[1]["amount"])
        assertNull(table.rows[1]["nonexistent"])
    }

    @Test
    fun `strips UTF-8 BOM, supports custom semicolon delimiter, comments, and trailing empty fields`() {
        val csv = "\uFEFF# comment line\r\na;b;c\r\n1;2;\r\n\r\n3;;5"
        val config = CsvConfig(delimiter = ';', commentPrefix = '#', ignoreEmptyLines = true)

        val rows = CsvParser.parseRows(csv, config)
        assertEquals(
            listOf(
                listOf("a", "b", "c"),
                listOf("1", "2", ""),
                listOf("3", "", "5"),
            ),
            rows,
        )
    }

    @Test
    fun `writer round-trips special characters via parser`() {
        val original = listOf(
            listOf("date", "payee", "note"),
            listOf("2026-11-24", "Café, \"Central\"", "Line 1\nLine 2"),
            listOf("2026-11-25", "Plain", ""),
        )
        val config = CsvConfig(delimiter = ';')
        val out = StringWriter()
        CsvWriter.writeRows(out, original, config)

        val parsed = CsvParser.parseRows(out.toString(), config)
        assertEquals(original, parsed)
    }
}
