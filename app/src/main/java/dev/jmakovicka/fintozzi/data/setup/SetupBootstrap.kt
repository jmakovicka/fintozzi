package dev.jmakovicka.fintozzi.data.setup

import androidx.compose.runtime.Immutable

/**
 * Minimum database prerequisite level required by a screen before its primary workflow or
 * standard empty-state hint is actionable.
 *
 * Mirrors the mandatory foreign-key topological ordering in
 * [dev.jmakovicka.fintozzi.db.dao.BackupDao.replaceAllData]:
 * 1. `Currency` (root; required by `Account`, `CurrencyExchangeRate`, `Budget`)
 * 2. `Account` (requires `Currency`; required by `Transaction`, `Budget`, `Scheduled`, `Planner`)
 * 3. `Transaction` (requires `Account`; required by `Reports`)
 *
 * Other root entities (`Category`, `Project`, `Payee`, `Attribute`) are optional foreign keys
 * and do not block creating accounts, transactions, or budgets.
 */
enum class SetupRequirement {
    /** Requires at least one currency (e.g., Accounts screen). */
    CURRENCIES,

    /** Requires at least one currency and one account (e.g., Blotter, Budgets, Scheduled, Planner). */
    ACCOUNTS,

    /** Requires at least one currency, account, and transaction (e.g., Reports screen). */
    TRANSACTIONS,
}

enum class SetupStep {
    CURRENCIES,
    ACCOUNTS,
    TRANSACTIONS,
}

@Immutable
data class SetupStepStatus(
    val step: SetupStep,
    val isCompleted: Boolean,
    val isCurrent: Boolean,
)

@Immutable
data class SetupBootstrapSnapshot(
    val hasCurrencies: Boolean,
    val hasAccounts: Boolean,
    val hasTransactions: Boolean,
) {
    /**
     * Returns the next incomplete [SetupStep] required to satisfy [requirement], or `null` once
     * all prerequisites are met so the screen can display its regular content or empty-state help.
     */
    fun nextMissingStep(requirement: SetupRequirement): SetupStep? = when (requirement) {
        SetupRequirement.CURRENCIES -> if (!hasCurrencies) SetupStep.CURRENCIES else null
        SetupRequirement.ACCOUNTS -> when {
            !hasCurrencies -> SetupStep.CURRENCIES
            !hasAccounts -> SetupStep.ACCOUNTS
            else -> null
        }
        SetupRequirement.TRANSACTIONS -> when {
            !hasCurrencies -> SetupStep.CURRENCIES
            !hasAccounts -> SetupStep.ACCOUNTS
            !hasTransactions -> SetupStep.TRANSACTIONS
            else -> null
        }
    }

    fun isSatisfied(requirement: SetupRequirement): Boolean = nextMissingStep(requirement) == null

    /**
     * Returns the ordered setup checklist steps shown for [requirement] with completion/active flags.
     */
    fun stepsFor(requirement: SetupRequirement): List<SetupStepStatus> {
        val orderedSteps = when (requirement) {
            SetupRequirement.CURRENCIES,
            SetupRequirement.ACCOUNTS,
            -> listOf(SetupStep.CURRENCIES, SetupStep.ACCOUNTS)
            SetupRequirement.TRANSACTIONS -> listOf(
                SetupStep.CURRENCIES,
                SetupStep.ACCOUNTS,
                SetupStep.TRANSACTIONS,
            )
        }
        val activeStep = nextMissingStep(requirement)
        return orderedSteps.map { step ->
            val completed = when (step) {
                SetupStep.CURRENCIES -> hasCurrencies
                SetupStep.ACCOUNTS -> hasCurrencies && hasAccounts
                SetupStep.TRANSACTIONS -> hasCurrencies && hasAccounts && hasTransactions
            }
            SetupStepStatus(
                step = step,
                isCompleted = completed,
                isCurrent = step == activeStep,
            )
        }
    }

    companion object {
        val EMPTY = SetupBootstrapSnapshot(
            hasCurrencies = false,
            hasAccounts = false,
            hasTransactions = false,
        )

        val ALL_READY = SetupBootstrapSnapshot(
            hasCurrencies = true,
            hasAccounts = true,
            hasTransactions = true,
        )
    }
}
