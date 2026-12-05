package dev.jmakovicka.fintozzi.data.blotter

import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.Money
import java.util.Locale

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
        from: Money,
        original: Money? = null,
        locale: Locale = Locale.getDefault(),
    ): String = formatRegularAmount(
        fromAmount = from.amount,
        fromCurrency = from.currency,
        originalFromAmount = original?.amount ?: Amount.ZERO,
        originalCurrency = original?.currency,
        locale = locale,
    )

    fun formatRegularAmount(
        fromAmount: Amount,
        fromCurrency: Currency?,
        originalFromAmount: Amount,
        originalCurrency: Currency?,
        locale: Locale = Locale.getDefault(),
    ): String {
        val primary = MoneyFormatter.formatAmount(
            amount = fromAmount,
            currency = fromCurrency,
            addPlus = true,
            locale = locale,
        )
        return if (originalCurrency != null) {
            val original = MoneyFormatter.formatAmount(
                amount = originalFromAmount,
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
        from: Money,
        to: Money,
        locale: Locale = Locale.getDefault(),
    ): String = formatTransferAmount(
        fromAmount = from.amount,
        fromCurrency = from.currency,
        toAmount = to.amount,
        toCurrency = to.currency,
        locale = locale,
    )

    fun formatTransferAmount(
        fromAmount: Amount,
        fromCurrency: Currency?,
        toAmount: Amount,
        toCurrency: Currency?,
        locale: Locale = Locale.getDefault(),
    ): String {
        val sameCurrency = fromCurrency != null && toCurrency != null && fromCurrency.id == toCurrency.id
        return if (sameCurrency) {
            MoneyFormatter.formatAmount(
                amount = fromAmount.abs(),
                currency = fromCurrency,
                addPlus = false,
                locale = locale,
            )
        } else {
            val fromText = MoneyFormatter.formatAmount(
                amount = fromAmount.abs(),
                currency = fromCurrency,
                addPlus = false,
                locale = locale,
            )
            val toText = MoneyFormatter.formatAmount(
                amount = toAmount.abs(),
                currency = toCurrency,
                addPlus = false,
                locale = locale,
            )
            "$fromText$TRANSFER_DELIMITER$toText"
        }
    }

    fun formatTransferBalance(
        fromBalance: Money?,
        toBalance: Money?,
        locale: Locale = Locale.getDefault(),
    ): String? = formatTransferBalance(
        fromBalance = fromBalance?.amount,
        fromCurrency = fromBalance?.currency,
        toBalance = toBalance?.amount,
        toCurrency = toBalance?.currency,
        locale = locale,
    )

    fun formatTransferBalance(
        fromBalance: Amount?,
        fromCurrency: Currency?,
        toBalance: Amount?,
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
