package dev.jmakovicka.fintozzi.data.blotter

import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Currency
import java.util.Locale
import kotlin.math.abs

object BlotterFormatting {

    const val TRANSFER_ARROW = "\u00BB"
    const val TRANSFER_DELIMITER = " $TRANSFER_ARROW "

    fun formatTransferTitle(fromAccountTitle: String, toAccountTitle: String): String =
        "$fromAccountTitle$TRANSFER_DELIMITER$toAccountTitle"

    fun formatTransferTitle(
        fromAccountId: AccountId,
        fromAccountTitle: String,
        toAccountId: AccountId,
        toAccountTitle: String,
        viewedAccountId: AccountId?,
    ): String = when {
        viewedAccountId == null || fromAccountId == toAccountId ->
            formatTransferTitle(fromAccountTitle, toAccountTitle)
        viewedAccountId == fromAccountId -> "$TRANSFER_ARROW $toAccountTitle"
        viewedAccountId == toAccountId -> "$fromAccountTitle $TRANSFER_ARROW"
        else -> formatTransferTitle(fromAccountTitle, toAccountTitle)
    }

    fun formatRegularTitle(
        categoryTitle: String?,
        payeeTitle: String?,
        note: String?,
    ): String {
        val extras = joinNonBlank(payeeTitle, note)
        val trimmedCategory = categoryTitle?.trim().orEmpty()
        return when {
            trimmedCategory.isNotEmpty() && extras.isNotEmpty() -> "$trimmedCategory ($extras)"
            trimmedCategory.isNotEmpty() -> trimmedCategory
            else -> extras
        }
    }

    fun formatSplitTitle(
        payeeTitle: String?,
        note: String?,
        fallbackLabel: String = "",
    ): String {
        val extras = joinNonBlank(note)
        val trimmedPayee = payeeTitle?.trim().orEmpty()
        return when {
            trimmedPayee.isNotEmpty() && extras.isNotEmpty() -> "[$trimmedPayee...] $extras"
            trimmedPayee.isNotEmpty() -> "[$trimmedPayee...]"
            extras.isNotEmpty() -> "[...] $extras"
            else -> fallbackLabel
        }
    }

    fun formatRegularAmount(
        fromAmount: Long,
        fromCurrency: Currency?,
        originalFromAmount: Long,
        originalCurrency: Currency?,
        locale: Locale = Locale.getDefault(),
    ): String {
        val primary = MoneyFormatter.formatAmount(
            amountMinorUnits = fromAmount,
            currency = fromCurrency,
            addPlus = true,
            locale = locale,
        )
        return if (originalCurrency != null) {
            val original = MoneyFormatter.formatAmount(
                amountMinorUnits = originalFromAmount,
                currency = originalCurrency,
                addPlus = true,
                locale = locale,
            )
            "$original ($primary)"
        } else {
            primary
        }
    }

    fun formatTransferAmount(
        fromAmount: Long,
        fromCurrency: Currency?,
        toAmount: Long,
        toCurrency: Currency?,
        locale: Locale = Locale.getDefault(),
    ): String {
        val sameCurrency = fromCurrency != null && toCurrency != null && fromCurrency.id == toCurrency.id
        return if (sameCurrency) {
            MoneyFormatter.formatAmount(
                amountMinorUnits = abs(fromAmount),
                currency = fromCurrency,
                addPlus = false,
                locale = locale,
            )
        } else {
            val fromText = MoneyFormatter.formatAmount(
                amountMinorUnits = abs(fromAmount),
                currency = fromCurrency,
                addPlus = false,
                locale = locale,
            )
            val toText = MoneyFormatter.formatAmount(
                amountMinorUnits = abs(toAmount),
                currency = toCurrency,
                addPlus = false,
                locale = locale,
            )
            "$fromText$TRANSFER_DELIMITER$toText"
        }
    }

    fun formatTransferBalance(
        fromBalance: Long?,
        fromCurrency: Currency?,
        toBalance: Long?,
        toCurrency: Currency?,
        locale: Locale = Locale.getDefault(),
    ): String? {
        val fromText = fromBalance?.let {
            MoneyFormatter.formatAmount(it, fromCurrency, addPlus = false, locale = locale)
        }
        val toText = toBalance?.let {
            MoneyFormatter.formatAmount(it, toCurrency, addPlus = false, locale = locale)
        }
        return when {
            fromText != null && toText != null -> "$fromText$TRANSFER_DELIMITER$toText"
            fromText != null -> fromText
            else -> toText
        }
    }

    private fun joinNonBlank(vararg parts: String?): String =
        parts.asSequence()
            .mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }
            .joinToString(separator = ": ")
}
