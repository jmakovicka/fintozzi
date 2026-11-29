package dev.jmakovicka.fintozzi.data.csv

/**
 * Shared RFC 4180 CSV schema and formatting constants used by both [CsvTransactionImportParser]
 * and [CsvTransactionExporter].
 */
object CsvTransactionSchema {

    const val COL_DATE = "date"
    const val COL_TIME = "time"
    const val COL_ACCOUNT = "account"
    const val COL_AMOUNT = "amount"
    const val COL_CURRENCY = "currency"
    const val COL_ORIGINAL_AMOUNT = "original amount"
    const val COL_ORIGINAL_CURRENCY = "original currency"
    const val COL_CATEGORY = "category"
    const val COL_PARENT = "parent"
    const val COL_PAYEE = "payee"
    const val COL_TAGS = "tags"
    const val LEGACY_COL_PROJECT = "project"
    const val COL_NOTE = "note"
    const val COL_STATUS = "status"

    const val CATEGORY_PATH_SEPARATOR = ":"
    const val TAG_SEPARATOR = ";"
    const val CRLF = "\r\n"

    val RFC_4180_CONFIG: CsvConfig = CsvConfig()

    val IMPORT_REQUIRED_COLUMNS: List<String> = listOf(COL_DATE, COL_AMOUNT)

    val EXPORT_HEADER: List<String> = listOf(
        COL_DATE,
        COL_TIME,
        COL_ACCOUNT,
        COL_AMOUNT,
        COL_CURRENCY,
        COL_ORIGINAL_AMOUNT,
        COL_ORIGINAL_CURRENCY,
        COL_CATEGORY,
        COL_PARENT,
        COL_PAYEE,
        COL_TAGS,
        COL_NOTE,
        COL_STATUS,
    )
}
