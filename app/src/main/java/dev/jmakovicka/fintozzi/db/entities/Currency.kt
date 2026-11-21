package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.Entity
import androidx.room3.PrimaryKey
import kotlin.time.Instant

@Entity
data class Currency(
    @PrimaryKey(autoGenerate = true)
    val id: CurrencyId = CurrencyId(0),
    val name: String,
    val title: String,
    val symbol: String,
    val isDefault: Boolean = false,
    val decimals: Int = MAX_DECIMALS,
    val decimalSeparator: String? = null,
    val groupSeparator: String? = null,
    val symbolFormat: SymbolFormat = SymbolFormat.RIGHT_SPACE,
    val updateDatetime: Instant? = null,
    val remoteKey: String? = null,
    val sortOrder: Int = 0,
    val isActive: Boolean = true
) {
    companion object {
        /**
         * Maximum number of digits after the decimal point for monetary amounts.
         *
         * All monetary `Long` values in the database are stored at this fixed scale
         * (`majorUnits * MINOR_UNIT_MULTIPLIER`), regardless of a currency's display [decimals].
         */
        const val MAX_DECIMALS: Int = 2

        /**
         * Multiplier converting major currency units to stored minor units (`10^MAX_DECIMALS`).
         */
        const val MINOR_UNIT_MULTIPLIER: Long = 100L

        /**
         * Clamps a currency's display [decimals] into the valid range `0..MAX_DECIMALS`.
         */
        fun clampDecimals(decimals: Int): Int = decimals.coerceIn(0, MAX_DECIMALS)
    }
}
