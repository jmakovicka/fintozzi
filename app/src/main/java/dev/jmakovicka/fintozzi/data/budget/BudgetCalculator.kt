package dev.jmakovicka.fintozzi.data.budget

import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterUtils
import dev.jmakovicka.fintozzi.data.blotter.BlotterPeriod
import dev.jmakovicka.fintozzi.data.category.CategoryTreeHelper
import dev.jmakovicka.fintozzi.data.preferences.FiscalYearStart
import dev.jmakovicka.fintozzi.data.totals.CurrencyTotalsBreakdown
import dev.jmakovicka.fintozzi.data.totals.HomeTotalSummary
import dev.jmakovicka.fintozzi.data.totals.TotalsCalculatorUtils
import dev.jmakovicka.fintozzi.db.dao.BudgetTransactionSlice
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Amount
import dev.jmakovicka.fintozzi.db.entities.Budget
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Tag
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import dev.jmakovicka.fintozzi.db.entities.sumOfAmount
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlin.time.Instant

enum class BudgetSortOrder {
    DATE,
    NAME,
    AMOUNT,
}

data class BudgetWithRelations(
    val budget: Budget,
    val categoryIds: Set<CategoryId>,
    val tagIds: Set<TagId>,
)

data class BudgetTransactionMatch(
    val transactionId: TransactionId,
    val accountId: AccountId,
    val signedAmount: Amount,
    val isIncomingLeg: Boolean,
)

data class BudgetComputedItem(
    val budget: Budget,
    val categoryIds: Set<CategoryId>,
    val tagIds: Set<TagId>,
    val effectiveCurrency: Currency?,
    val targetAccount: Account?,
    val isCurrencyScope: Boolean,
    val spent: Amount,
    val balance: Amount,
    val isSaving: Boolean,
    val isRecurring: Boolean,
    val progress: Float,
    val isOverBudget: Boolean,
    val isGoalReached: Boolean,
    val categoryTitles: List<String>,
    val tagTitles: List<String>,
)

object BudgetCalculator {

    fun filterBudgetsByPeriod(
        budgets: List<BudgetWithRelations>,
        period: BlotterPeriod?,
        today: LocalDate,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
        firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
        fiscalYearStart: FiscalYearStart = FiscalYearStart.DEFAULT,
    ): List<BudgetWithRelations> {
        if (period == null) return budgets
        val dateRange = period.toDateRange(
            today = today,
            firstDayOfWeek = firstDayOfWeek,
            fiscalYearStart = fiscalYearStart,
        )
        val rangeStart = dateRange.start.atStartOfDayIn(timeZone)
        val rangeEnd = BudgetRecurrence.endOfDayInstant(dateRange.endInclusive, timeZone)

        return budgets.filter { item ->
            val start = item.budget.startDate
            val end = item.budget.endDate
            (start == null || start <= rangeEnd) && (end == null || end >= rangeStart)
        }
    }

    fun sortBudgets(
        budgets: List<BudgetComputedItem>,
        sortOrder: BudgetSortOrder,
    ): List<BudgetComputedItem> {
        val comparator = when (sortOrder) {
            BudgetSortOrder.DATE -> compareByDescending<BudgetComputedItem> {
                it.budget.startDate ?: Instant.DISTANT_PAST
            }.thenBy { it.budget.sortOrder }
                .thenBy { it.budget.title.orEmpty().lowercase() }
                .thenByDescending { it.budget.id.value }

            BudgetSortOrder.NAME -> compareBy<BudgetComputedItem> {
                it.budget.title.orEmpty().lowercase()
            }.thenByDescending { it.budget.startDate ?: Instant.DISTANT_PAST }
                .thenByDescending { it.budget.id.value }

            BudgetSortOrder.AMOUNT -> compareByDescending<BudgetComputedItem> {
                it.budget.amount.abs()
            }.thenByDescending { it.budget.startDate ?: Instant.DISTANT_PAST }
                .thenBy { it.budget.title.orEmpty().lowercase() }
        }
        return budgets.sortedWith(comparator)
    }

    /**
     * Matches leaf regular transactions against [item] using Financisto's exact
     * `Budget.createWhere` + `v_blotter_for_account_with_splits` semantics.
     */
    fun matchTransactions(
        item: BudgetWithRelations,
        transactions: List<BudgetTransactionSlice>,
        accountsById: Map<AccountId, Account>,
        allCategories: List<Category>,
    ): List<BudgetTransactionMatch> {
        val budget = item.budget
        val effectiveCategoryIds = if (item.categoryIds.isNotEmpty() && budget.includeSubcategories) {
            BlotterFilterUtils.expandCategoryIds(item.categoryIds, allCategories)
        } else {
            item.categoryIds
        }
        val hasCategories = item.categoryIds.isNotEmpty()
        val hasTags = item.tagIds.isNotEmpty()
        val targetCurrencyId = budget.budgetCurrencyId
            ?: if (budget.budgetAccountId == null) budget.currencyId else null
        val targetAccountId = if (budget.budgetCurrencyId == null) budget.budgetAccountId else null

        val matches = ArrayList<BudgetTransactionMatch>()
        for (tx in transactions) {
            if (budget.startDate != null && tx.datetime < budget.startDate) continue
            if (budget.endDate != null && tx.datetime > budget.endDate) continue

            if (!matchesCategoryAndTag(
                    tx = tx,
                    hasCategories = hasCategories,
                    effectiveCategoryIds = effectiveCategoryIds,
                    hasTags = hasTags,
                    tagIds = item.tagIds,
                    easeConditions = budget.expanded,
                )
            ) {
                continue
            }

            // Outgoing leg (always present on a transaction)
            val fromMatchesScope = matchesAccountScope(
                accountId = tx.fromAccountId,
                targetCurrencyId = targetCurrencyId,
                targetAccountId = targetAccountId,
                accountsById = accountsById,
            )
            if (fromMatchesScope && (budget.includeCredit || tx.fromAmount.isNegative)) {
                matches.add(
                    BudgetTransactionMatch(
                        transactionId = tx.id,
                        accountId = tx.fromAccountId,
                        signedAmount = tx.fromAmount,
                        isIncomingLeg = false,
                    ),
                )
            }

            // Incoming leg (present on transfers)
            val toAccountId = tx.toAccountId
            if (toAccountId != null) {
                val toMatchesScope = matchesAccountScope(
                    accountId = toAccountId,
                    targetCurrencyId = targetCurrencyId,
                    targetAccountId = targetAccountId,
                    accountsById = accountsById,
                )
                if (toMatchesScope && (budget.includeCredit || tx.toAmount.isNegative)) {
                    matches.add(
                        BudgetTransactionMatch(
                            transactionId = tx.id,
                            accountId = toAccountId,
                            signedAmount = tx.toAmount,
                            isIncomingLeg = true,
                        ),
                    )
                }
            }
        }
        return matches
    }

    fun computeBudget(
        item: BudgetWithRelations,
        transactions: List<BudgetTransactionSlice>,
        accountsById: Map<AccountId, Account>,
        currenciesById: Map<CurrencyId, Currency>,
        allCategories: List<Category>,
        categoriesById: Map<CategoryId, Category>,
        tagsById: Map<TagId, Tag>,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
        categoryDisplayNames: Map<CategoryId, String> = CategoryTreeHelper.buildDisambiguatedNames(allCategories),
    ): BudgetComputedItem {
        val budget = item.budget
        val matches = matchTransactions(
            item = item,
            transactions = transactions,
            accountsById = accountsById,
            allCategories = allCategories,
        )
        val spent = matches.sumOfAmount { it.signedAmount }
        val balance = budget.amount + spent
        val isSaving = budget.amount.isNegative
        val targetAbs = budget.amount.abs()

        val progress = when {
            targetAbs.isZero -> 0f
            isSaving -> (spent.value.toFloat() / targetAbs.value.toFloat()).coerceIn(0f, 1f)
            else -> (balance.value.toFloat() / targetAbs.value.toFloat()).coerceIn(0f, 1f)
        }
        val isOverBudget = !isSaving && balance.isNegative
        val isGoalReached = isSaving && targetAbs.isPositive && !balance.isNegative

        val isCurrencyScope = budget.budgetCurrencyId != null ||
            (budget.budgetAccountId == null && budget.currencyId != null)
        val targetAccount = if (budget.budgetCurrencyId == null) {
            budget.budgetAccountId?.let(accountsById::get)
        } else {
            null
        }
        val effectiveCurrencyId = budget.budgetCurrencyId
            ?: targetAccount?.currencyId
            ?: budget.currencyId
        val effectiveCurrency = effectiveCurrencyId?.let(currenciesById::get)

        val isRecurring = budget.parentBudgetId != null ||
            BudgetRecurrence.parse(
                raw = budget.recur,
                fallbackStart = budget.startDate,
                fallbackEnd = budget.endDate,
                timeZone = timeZone,
            ).isRecurring

        val categoryTitles = item.categoryIds
            .mapNotNull { id ->
                (categoryDisplayNames[id] ?: categoriesById[id]?.title)
                    ?.trim()
                    ?.takeIf(String::isNotEmpty)
            }
            .sortedBy { it.lowercase() }
        val tagTitles = item.tagIds
            .mapNotNull { tagsById[it]?.title?.trim()?.takeIf(String::isNotEmpty) }
            .sortedBy { it.lowercase() }

        return BudgetComputedItem(
            budget = budget,
            categoryIds = item.categoryIds,
            tagIds = item.tagIds,
            effectiveCurrency = effectiveCurrency,
            targetAccount = targetAccount,
            isCurrencyScope = isCurrencyScope,
            spent = spent,
            balance = balance,
            isSaving = isSaving,
            isRecurring = isRecurring,
            progress = progress,
            isOverBudget = isOverBudget,
            isGoalReached = isGoalReached,
            categoryTitles = categoryTitles,
            tagTitles = tagTitles,
        )
    }

    fun computeBudgets(
        budgets: List<BudgetWithRelations>,
        transactions: List<BudgetTransactionSlice>,
        accounts: List<Account>,
        currencies: List<Currency>,
        categories: List<Category>,
        tags: List<Tag>,
        period: BlotterPeriod?,
        sortOrder: BudgetSortOrder,
        today: LocalDate,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
        firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
        fiscalYearStart: FiscalYearStart = FiscalYearStart.DEFAULT,
    ): List<BudgetComputedItem> {
        val filtered = filterBudgetsByPeriod(
            budgets = budgets,
            period = period,
            today = today,
            timeZone = timeZone,
            firstDayOfWeek = firstDayOfWeek,
            fiscalYearStart = fiscalYearStart,
        )
        if (filtered.isEmpty()) return emptyList()

        val accountsById = accounts.associateBy { it.id }
        val currenciesById = currencies.associateBy { it.id }
        val categoriesById = categories.associateBy { it.id }
        val categoryDisplayNames = CategoryTreeHelper.buildDisambiguatedNames(categories)
        val tagsById = tags.associateBy { it.id }

        val computed = filtered.map { item ->
            computeBudget(
                item = item,
                transactions = transactions,
                accountsById = accountsById,
                currenciesById = currenciesById,
                allCategories = categories,
                categoriesById = categoriesById,
                tagsById = tagsById,
                timeZone = timeZone,
                categoryDisplayNames = categoryDisplayNames,
            )
        }
        return sortBudgets(computed, sortOrder)
    }

    /**
     * Computes per-currency and home-currency totals for [computedBudgets], mirroring Financisto's
     * `BudgetsTotalCalculator` (summing remaining `balance = amount + spent` per currency).
     */
    fun calculateTotalsBreakdown(
        computedBudgets: List<BudgetComputedItem>,
        currencies: Map<CurrencyId, Currency>,
        exchangeRates: List<CurrencyExchangeRate>,
    ): CurrencyTotalsBreakdown {
        if (currencies.isEmpty() || computedBudgets.isEmpty()) {
            val homeCurrency = TotalsCalculatorUtils.resolveHomeCurrency(currencies)
            return if (homeCurrency != null) {
                CurrencyTotalsBreakdown(
                    entries = emptyList(),
                    homeTotal = HomeTotalSummary.Value(amount = Amount.ZERO, currency = homeCurrency),
                )
            } else {
                CurrencyTotalsBreakdown.EMPTY
            }
        }

        val withCurrency = computedBudgets.filter { it.effectiveCurrency != null }
        val homeCurrency = TotalsCalculatorUtils.resolveHomeCurrency(
            currencies = currencies,
            preferredCurrencies = withCurrency.mapNotNull { it.effectiveCurrency },
        ) ?: return CurrencyTotalsBreakdown.EMPTY

        return TotalsCalculatorUtils.calculateTotalsBreakdown(
            items = withCurrency,
            currencies = currencies,
            exchangeRates = exchangeRates,
            homeCurrency = homeCurrency,
            currencyIdSelector = { it.effectiveCurrency!!.id },
            amountSelector = { it.balance },
            fallbackCurrencyProvider = { id, group ->
                group.first().effectiveCurrency ?: CurrencyTotalsBreakdown.fallbackCurrency(id)
            },
        )
    }

    /**
     * Computes per-currency and home-currency totals for the transactions matched by a single
     * budget [item], grouping each matched transaction leg by its account currency and converting
     * non-home currencies using [exchangeRates].
     */
    fun calculateBlotterTotalsBreakdown(
        item: BudgetWithRelations,
        transactions: List<BudgetTransactionSlice>,
        accountsById: Map<AccountId, Account>,
        currencies: Map<CurrencyId, Currency>,
        allCategories: List<Category>,
        exchangeRates: List<CurrencyExchangeRate>,
    ): CurrencyTotalsBreakdown {
        val matches = matchTransactions(
            item = item,
            transactions = transactions,
            accountsById = accountsById,
            allCategories = allCategories,
        )
        if (matches.isEmpty()) return CurrencyTotalsBreakdown.EMPTY

        val budget = item.budget
        val fallbackCurrencyId = budget.budgetCurrencyId
            ?: budget.budgetAccountId?.let { accountsById[it]?.currencyId }
            ?: budget.currencyId
        val fallbackCurrency = fallbackCurrencyId?.let(currencies::get)

        val resolvedMatches = matches.mapNotNull { match ->
            val currencyId = accountsById[match.accountId]?.currencyId ?: fallbackCurrencyId
                ?: return@mapNotNull null
            match to currencyId
        }
        if (resolvedMatches.isEmpty()) return CurrencyTotalsBreakdown.EMPTY

        val homeCurrency = TotalsCalculatorUtils.resolveHomeCurrency(
            currencies = currencies,
            preferredCurrencies = resolvedMatches.mapNotNull { (_, cid) -> currencies[cid] },
            fallbackCurrency = fallbackCurrency,
        ) ?: return CurrencyTotalsBreakdown.EMPTY

        return TotalsCalculatorUtils.calculateTotalsBreakdown(
            items = resolvedMatches,
            currencies = currencies,
            exchangeRates = exchangeRates,
            homeCurrency = homeCurrency,
            currencyIdSelector = { (_, cid) -> cid },
            amountSelector = { (match, _) -> match.signedAmount },
        )
    }

    private fun matchesCategoryAndTag(
        tx: BudgetTransactionSlice,
        hasCategories: Boolean,
        effectiveCategoryIds: Set<CategoryId>,
        hasTags: Boolean,
        tagIds: Set<TagId>,
        easeConditions: Boolean,
    ): Boolean {
        val matchesCategory = tx.categoryId != null && tx.categoryId in effectiveCategoryIds
        val matchesTag = tx.tagIds.any { it in tagIds }
        return when {
            hasCategories && hasTags -> {
                if (easeConditions) matchesCategory || matchesTag else matchesCategory && matchesTag
            }
            hasCategories -> matchesCategory
            hasTags -> matchesTag
            else -> true
        }
    }

    private fun matchesAccountScope(
        accountId: AccountId,
        targetCurrencyId: CurrencyId?,
        targetAccountId: AccountId?,
        accountsById: Map<AccountId, Account>,
    ): Boolean = when {
        targetCurrencyId != null -> accountsById[accountId]?.currencyId == targetCurrencyId
        targetAccountId != null -> accountId == targetAccountId
        else -> true
    }
}
