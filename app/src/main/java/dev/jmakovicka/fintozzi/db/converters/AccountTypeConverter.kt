package dev.jmakovicka.fintozzi.db.converters

import androidx.room3.ColumnTypeConverter
import dev.jmakovicka.fintozzi.db.entities.AccountType

class AccountTypeConverter {
    @ColumnTypeConverter
    fun fromName(value: String?): AccountType? {
        return value?.let { AccountType.valueOf(it) }
    }

    @ColumnTypeConverter
    fun toName(type: AccountType?): String? {
        return type?.name
    }
}
