package dev.jmakovicka.fintozzi.data.common

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

object ExportFileNameUtils {

    private val TIMESTAMP_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS", Locale.ROOT)

    /**
     * Formats a timestamped file name such as `20261125_143015_123.csv` using ASCII digits
     * regardless of the device locale.
     */
    fun generateTimestampedFileName(
        extension: String,
        now: LocalDateTime = LocalDateTime.now(),
    ): String {
        val cleanExtension = extension.trimStart('.')
        return "${now.format(TIMESTAMP_FORMATTER)}.$cleanExtension"
    }
}
