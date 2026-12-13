package dev.jmakovicka.fintozzi.data.notification

import dev.jmakovicka.fintozzi.data.common.EntityFilterUtils
import dev.jmakovicka.fintozzi.data.notification.specialization.SpecializedAccountHint
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import java.util.Locale

/**
 * Pure-Kotlin account matcher shared between [NotificationTransactionProcessor] and the template
 * editor's live pattern tester so both resolve identical accounts in the same priority order.
 */
object NotificationAccountResolver {

    private const val MIN_SUBSTRING_TITLE_LENGTH = 3

    private val ACCOUNT_RESOLUTION_COMPARATOR: Comparator<Account> =
        EntityFilterUtils.ACCOUNT_COMPARATOR.thenBy { it.id.value }

    /**
     * Resolves an account for a [dev.jmakovicka.fintozzi.data.notification.specialization.NotificationSpecialization]
     * matching financisto-holo's priority:
     * 1. Card last-4 substring match on `Account.number`
     * 2. Exact, then case-insensitive match on `Account.title`
     * 3. Card label substring match on `Account.number`
     * 4. Account title (length >= 3) contained in the card label (when enabled by the hint)
     */
    fun resolveSpecializedAccount(
        hint: SpecializedAccountHint,
        allAccounts: List<Account>,
        onAmbiguousNumberMatch: ((needle: String, matches: List<Account>) -> Unit)? = null,
    ): Account? {
        val ordered = allAccounts.sortedWith(ACCOUNT_RESOLUTION_COMPARATOR)

        val last4 = hint.cardLast4?.trim()?.takeIf(String::isNotEmpty)
        if (last4 != null) {
            findFirstByNumberSubstring(last4, ordered, onAmbiguousNumberMatch)?.let { return it }
        }

        val label = hint.accountLabel?.trim()?.takeIf(String::isNotEmpty) ?: return null

        findByTitle(label, ordered)?.let { return it }

        findFirstByNumberSubstring(label, ordered, onAmbiguousNumberMatch)?.let { return it }

        if (hint.matchLabelAsTitleSubstring) {
            val labelLower = label.lowercase(Locale.ROOT)
            ordered.firstOrNull { account ->
                val title = account.title.trim()
                title.length >= MIN_SUBSTRING_TITLE_LENGTH &&
                    labelLower.contains(title.lowercase(Locale.ROOT))
            }?.let { return it }
        }

        return null
    }

    fun resolveFromAccount(
        accountName: String?,
        accountDigits: String?,
        fallbackAccountId: AccountId?,
        allAccounts: List<Account>,
        onAmbiguousNumberMatch: ((needle: String, matches: List<Account>) -> Unit)? = null,
    ): Account? {
        val ordered = allAccounts.sortedWith(ACCOUNT_RESOLUTION_COMPARATOR)
        if (!accountName.isNullOrBlank()) {
            findByTitle(accountName, ordered)?.let { return it }
        }
        if (!accountDigits.isNullOrBlank()) {
            findFirstByNumberSubstring(accountDigits, ordered, onAmbiguousNumberMatch)?.let { return it }
        }
        return fallbackAccountId?.let { id -> ordered.firstOrNull { it.id == id } }
    }

    fun resolveToAccount(
        transferToAccountName: String?,
        fallbackToAccountId: AccountId?,
        fromAccountId: AccountId?,
        allAccounts: List<Account>,
    ): Account? {
        val ordered = allAccounts.sortedWith(ACCOUNT_RESOLUTION_COMPARATOR)
        val candidate = transferToAccountName
            ?.takeIf(String::isNotBlank)
            ?.let { findByTitle(it, ordered) }
            ?: fallbackToAccountId?.let { id -> ordered.firstOrNull { it.id == id } }
        return candidate?.takeIf { it.id != fromAccountId }
    }

    private fun findByTitle(name: String, orderedAccounts: List<Account>): Account? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return null
        return orderedAccounts.firstOrNull { it.title.trim() == trimmed }
            ?: orderedAccounts.firstOrNull { it.title.trim().equals(trimmed, ignoreCase = true) }
    }

    private fun findFirstByNumberSubstring(
        needle: String,
        orderedAccounts: List<Account>,
        onAmbiguousNumberMatch: ((needle: String, matches: List<Account>) -> Unit)?,
    ): Account? {
        val trimmed = needle.trim()
        if (trimmed.isEmpty()) return null
        val matches = orderedAccounts.filter { account ->
            account.number?.contains(trimmed, ignoreCase = true) == true
        }
        if (matches.isEmpty()) return null
        if (matches.size > 1) {
            onAmbiguousNumberMatch?.invoke(trimmed, matches)
        }
        return matches.first()
    }
}
