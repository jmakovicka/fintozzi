package dev.jmakovicka.fintozzi.data.preferences

/**
 * Identifies a distinct SAF document picker workflow whose last-visited directory is remembered
 * independently from other file pickers in the app.
 */
enum class FilePickerLocation(
    val storageKey: String,
) {
    /** Shared by manual database backup and manual/onboarding database restore. */
    DATABASE_BACKUP("database_backup"),
    CSV_EXPORT("csv_export"),
    CSV_IMPORT("csv_import"),
}
