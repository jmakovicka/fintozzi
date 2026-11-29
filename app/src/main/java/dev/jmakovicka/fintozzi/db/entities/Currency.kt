package dev.jmakovicka.fintozzi.db.entities

import androidx.room3.Entity
import androidx.room3.PrimaryKey
import kotlin.math.abs
import kotlin.math.pow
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
    val sortOrder: Int = 0,
    val isActive: Boolean = true
) {
    /**
     * Number of fractional digits used to store [Amount] minor units for this currency.
     *
     * Currently uniform ([MAX_DECIMALS]) across all currencies; per-currency storage precision
     * can be enabled in a future phase by changing this single source of truth alongside DB
     * rescaling on precision edits.
     */
    val storageDecimals: Int
        get() = MAX_DECIMALS

    /**
     * Number of fractional digits displayed when formatting amounts in this currency,
     * clamped into `0..storageDecimals`.
     */
    val displayDecimals: Int
        get() = decimals.coerceIn(0, storageDecimals)

    companion object {
        /**
         * Maximum number of digits after the decimal point for monetary amounts.
         *
         * All monetary [Amount] values in the database are currently stored at this fixed scale
         * (`majorUnits * MINOR_UNIT_MULTIPLIER`), regardless of a currency's display [decimals].
         */
        const val MAX_DECIMALS: Int = 2

        /**
         * Multiplier converting major currency units to stored minor units (`10^MAX_DECIMALS`).
         */
        const val MINOR_UNIT_MULTIPLIER: Long = 100L

        private val POWERS_OF_TEN_LONG: LongArray = longArrayOf(
            1L,
            10L,
            100L,
            1_000L,
            10_000L,
            100_000L,
            1_000_000L,
            10_000_000L,
            100_000_000L,
            1_000_000_000L,
            10_000_000_000L,
            100_000_000_000L,
            1_000_000_000_000L,
            10_000_000_000_000L,
            100_000_000_000_000L,
            1_000_000_000_000_000L,
            10_000_000_000_000_000L,
            100_000_000_000_000_000L,
            1_000_000_000_000_000_000L,
        )

        /**
         * Exact `10^[decimals]` multiplier for `0..18`.
         */
        fun minorUnitMultiplier(decimals: Int): Long {
            require(decimals in POWERS_OF_TEN_LONG.indices) {
                "Decimals must be in 0..${POWERS_OF_TEN_LONG.lastIndex}, got $decimals"
            }
            return POWERS_OF_TEN_LONG[decimals]
        }

        /**
         * Multiplies [value] by `10^[powerOfTen]` using exact integer powers of ten where possible
         * (dividing for negative exponents to avoid binary representation error in `0.1^k`).
         */
        fun scaleDoubleByPowerOfTen(value: Double, powerOfTen: Int): Double {
            if (powerOfTen == 0) return value
            val absPow = abs(powerOfTen)
            val factor = if (absPow in POWERS_OF_TEN_LONG.indices) {
                POWERS_OF_TEN_LONG[absPow].toDouble()
            } else {
                10.0.pow(absPow)
            }
            return if (powerOfTen > 0) value * factor else value / factor
        }

        fun storageDecimalsOf(currency: Currency?): Int = currency?.storageDecimals ?: MAX_DECIMALS

        fun displayDecimalsOf(currency: Currency?): Int = currency?.displayDecimals ?: MAX_DECIMALS

        /**
         * Clamps a currency's display [decimals] into the valid range `0..maxDecimals`.
         */
        fun clampDecimals(decimals: Int, maxDecimals: Int = MAX_DECIMALS): Int =
            decimals.coerceIn(0, maxDecimals)
    }
}
