package dev.jmakovicka.fintozzi.data.preferences

import java.util.Locale

data class AutoBackupTime(
    val hour: Int = DEFAULT_HOUR,
    val minute: Int = DEFAULT_MINUTE,
) {
    init {
        require(hour in 0..23) { "hour must be in 0..23, was $hour" }
        require(minute in 0..59) { "minute must be in 0..59, was $minute" }
    }

    fun toStorageValue(): Int = hour * 100 + minute

    fun format24Hour(): String = "%02d:%02d".format(Locale.ROOT, hour, minute)

    companion object {
        const val DEFAULT_HOUR = 6
        const val DEFAULT_MINUTE = 0
        val DEFAULT = AutoBackupTime(DEFAULT_HOUR, DEFAULT_MINUTE)

        fun fromStorageValue(value: Int): AutoBackupTime {
            val hour = value / 100
            val minute = value % 100
            return if (hour in 0..23 && minute in 0..59) {
                AutoBackupTime(hour = hour, minute = minute)
            } else {
                DEFAULT
            }
        }
    }
}

enum class AutoBackupRunOutcome(val storageKey: String) {
    SAVED("saved"),
    SKIPPED_UNCHANGED("skipped_unchanged"),
    FAILED("failed");

    companion object {
        fun fromStorageKey(key: String?): AutoBackupRunOutcome? =
            entries.firstOrNull { it.storageKey == key }
    }
}

data class AutoBackupSettings(
    val folderUri: String? = null,
    val folderDisplayName: String? = null,
    val reminderEnabled: Boolean = true,
    val enabled: Boolean = false,
    val time: AutoBackupTime = AutoBackupTime.DEFAULT,
    val warningEnabled: Boolean = true,
    val lastRunTimestampMillis: Long? = null,
    val lastRunOutcome: AutoBackupRunOutcome? = null,
    val lastBackupFileName: String? = null,
    val lastBackupFileUri: String? = null,
) {
    val hasFolder: Boolean
        get() = !folderUri.isNullOrBlank()
}

data class AutoBackupFailureNotice(
    val errorMessage: String,
    val timestampMillis: Long,
)

sealed interface AutoBackupStartupNotice {
    data object None : AutoBackupStartupNotice
    data object EnableReminder : AutoBackupStartupNotice
    data class LastRunFailed(val notice: AutoBackupFailureNotice) : AutoBackupStartupNotice
}
