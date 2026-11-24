package dev.jmakovicka.fintozzi.data.csv

import java.io.BufferedReader
import java.io.Reader
import java.io.StringReader
import java.io.Writer

/**
 * Configuration for [CsvParser] and [CsvWriter].
 *
 * Designed to support both bundled RFC 4180 CSV assets (such as `currencies.csv`) and
 * user-configurable CSV import/export files (custom delimiters such as `,`, `;`, or `\t`).
 */
data class CsvConfig(
    val delimiter: Char = ',',
    val quote: Char = '"',
    val ignoreEmptyLines: Boolean = true,
    val commentPrefix: Char? = null,
)

/**
 * A single CSV row paired with its column index map from [CsvTable.headers].
 */
data class CsvRow(
    val values: List<String>,
    private val headerIndex: Map<String, Int>,
) {
    operator fun get(index: Int): String? = values.getOrNull(index)

    operator fun get(headerName: String): String? = headerIndex[headerName]?.let(values::getOrNull)

    val size: Int get() = values.size
}

/**
 * Parsed CSV document with a header row and typed [CsvRow] accessors.
 */
data class CsvTable(
    val headers: List<String>,
    val rows: List<CsvRow>,
)

/**
 * Lightweight, zero-dependency, streaming RFC 4180 CSV parser.
 *
 * Supports:
 * - UTF-8 BOM stripping on the first character
 * - Quoted fields containing delimiters, embedded newlines (`\r\n`, `\n`, `\r`), and doubled quotes (`""`)
 * - Configurable field delimiter, quote character, empty-line skipping, and comment lines
 * - Trailing empty fields (e.g., `a,b,` yields `["a", "b", ""]`)
 */
object CsvParser {

    private const val UTF8_BOM = '\uFEFF'

    fun parseRows(text: String, config: CsvConfig = CsvConfig()): List<List<String>> =
        StringReader(text).use { parseRows(it, config) }

    fun parseRows(reader: Reader, config: CsvConfig = CsvConfig()): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        forEachRow(reader, config) { rows.add(it) }
        return rows
    }

    fun parseWithHeader(text: String, config: CsvConfig = CsvConfig()): CsvTable =
        StringReader(text).use { parseWithHeader(it, config) }

    fun parseWithHeader(reader: Reader, config: CsvConfig = CsvConfig()): CsvTable {
        var headers: List<String>? = null
        var headerIndex: Map<String, Int> = emptyMap()
        val rows = mutableListOf<CsvRow>()

        forEachRow(reader, config) { rawRow ->
            if (headers == null) {
                val trimmedHeaders = rawRow.map { it.trim() }
                headers = trimmedHeaders
                headerIndex = buildMap(trimmedHeaders.size) {
                    trimmedHeaders.forEachIndexed { idx, name ->
                        if (name.isNotEmpty() && name !in this) {
                            put(name, idx)
                        }
                    }
                }
            } else {
                rows.add(CsvRow(values = rawRow, headerIndex = headerIndex))
            }
        }

        return CsvTable(headers = headers.orEmpty(), rows = rows)
    }

    /**
     * Streams CSV rows one by one from [reader] without buffering the entire file in memory.
     */
    fun forEachRow(
        reader: Reader,
        config: CsvConfig = CsvConfig(),
        onRow: (List<String>) -> Unit,
    ) {
        val buffered = if (reader is BufferedReader) reader else BufferedReader(reader)
        val delimiter = config.delimiter
        val quote = config.quote
        val commentPrefix = config.commentPrefix

        val currentRow = mutableListOf<String>()
        val currentField = StringBuilder()

        var inQuotes = false
        var fieldHasContent = false
        var atRowStart = true
        var firstCharOfStream = true
        var pendingChar: Int = -1

        fun readNext(): Int {
            if (pendingChar != -1) {
                val ch = pendingChar
                pendingChar = -1
                return ch
            }
            return buffered.read()
        }

        fun emitCurrentRow() {
            currentRow.add(currentField.toString())
            currentField.setLength(0)

            val isEmpty = currentRow.size == 1 && currentRow[0].isEmpty()
            if (!isEmpty || !config.ignoreEmptyLines) {
                onRow(currentRow.toList())
            }
            currentRow.clear()
            fieldHasContent = false
            atRowStart = true
        }

        while (true) {
            var code = readNext()
            if (code == -1) break

            if (firstCharOfStream) {
                firstCharOfStream = false
                if (code.toChar() == UTF8_BOM) {
                    code = readNext()
                    if (code == -1) break
                }
            }

            val ch = code.toChar()

            if (atRowStart && !inQuotes && commentPrefix != null && ch == commentPrefix) {
                // Skip until end of line
                while (true) {
                    val next = readNext()
                    if (next == -1 || next.toChar() == '\n') break
                    if (next.toChar() == '\r') {
                        val afterCr = readNext()
                        if (afterCr != -1 && afterCr.toChar() != '\n') {
                            pendingChar = afterCr
                        }
                        break
                    }
                }
                continue
            }

            if (inQuotes) {
                if (ch == quote) {
                    val next = readNext()
                    if (next != -1 && next.toChar() == quote) {
                        currentField.append(quote)
                    } else {
                        inQuotes = false
                        if (next != -1) {
                            pendingChar = next
                        }
                    }
                } else {
                    currentField.append(ch)
                }
            } else {
                when (ch) {
                    quote -> {
                        if (!fieldHasContent) {
                            inQuotes = true
                            fieldHasContent = true
                            atRowStart = false
                        } else {
                            currentField.append(ch)
                        }
                    }
                    delimiter -> {
                        currentRow.add(currentField.toString())
                        currentField.setLength(0)
                        fieldHasContent = false
                        atRowStart = false
                    }
                    '\r' -> {
                        val next = readNext()
                        if (next != -1 && next.toChar() != '\n') {
                            pendingChar = next
                        }
                        emitCurrentRow()
                    }
                    '\n' -> {
                        emitCurrentRow()
                    }
                    else -> {
                        currentField.append(ch)
                        fieldHasContent = true
                        atRowStart = false
                    }
                }
            }
        }

        if (currentRow.isNotEmpty() || fieldHasContent || inQuotes) {
            emitCurrentRow()
        }
    }
}

/**
 * Companion RFC 4180 CSV writer for reusable export support.
 */
object CsvWriter {

    fun formatRow(fields: List<String>, config: CsvConfig = CsvConfig()): String = buildString {
        fields.forEachIndexed { index, field ->
            if (index > 0) append(config.delimiter)
            val needsQuoting = field.any {
                it == config.delimiter || it == config.quote || it == '\r' || it == '\n'
            }
            if (needsQuoting) {
                append(config.quote)
                for (ch in field) {
                    if (ch == config.quote) append(config.quote)
                    append(ch)
                }
                append(config.quote)
            } else {
                append(field)
            }
        }
    }

    fun writeRows(
        writer: Writer,
        rows: Iterable<List<String>>,
        config: CsvConfig = CsvConfig(),
        lineSeparator: String = "\r\n",
    ) {
        for (row in rows) {
            writer.write(formatRow(row, config))
            writer.write(lineSeparator)
        }
    }
}
