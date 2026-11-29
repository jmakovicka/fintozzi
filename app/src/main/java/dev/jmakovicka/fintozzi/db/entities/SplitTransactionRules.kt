package dev.jmakovicka.fintozzi.db.entities

/**
 * Single source of truth for split-child account ownership and transfer direction.
 *
 * A split child belongs to its parent's account (`parentFromAccountId`) on exactly one side:
 * - Category split: `fromAccountId == parentFromAccountId`, `toAccountId == null`
 * - Transfer-out split (`parent -> other`): `fromAccountId == parentFromAccountId`,
 *   `toAccountId != null && toAccountId != parentFromAccountId`
 * - Transfer-in split (`other -> parent`): `toAccountId == parentFromAccountId`,
 *   `fromAccountId != parentFromAccountId`
 */
object SplitTransactionRules {

    fun isTransferInSplit(split: Transaction, parentFromAccountId: AccountId): Boolean =
        split.toAccountId == parentFromAccountId && split.fromAccountId != parentFromAccountId

    fun isValidSplitAccounts(split: Transaction, parentFromAccountId: AccountId): Boolean =
        split.fromAccountId == parentFromAccountId || split.toAccountId == parentFromAccountId

    /**
     * Returns the signed amount that [split] contributes to [parentFromAccountId].
     */
    fun parentAccountAmount(split: Transaction, parentFromAccountId: AccountId): Amount =
        if (isTransferInSplit(split, parentFromAccountId)) {
            split.toAmount
        } else {
            split.fromAmount
        }
}
