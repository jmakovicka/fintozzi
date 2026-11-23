package dev.jmakovicka.fintozzi.data.budget

import dev.jmakovicka.fintozzi.data.blotter.BlotterFilterUtils
import dev.jmakovicka.fintozzi.data.blotter.BlotterPeriod
import dev.jmakovicka.fintozzi.data.totals.CurrencyTotalEntry
import dev.jmakovicka.fintozzi.data.totals.CurrencyTotalsBreakdown
import dev.jmakovicka.fintozzi.data.totals.HomeTotalSummary
import dev.jmakovicka.fintozzi.db.dao.BudgetTransactionSlice
import dev.jmakovicka.fintozzi.db.entities.Account
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.Budget
import dev.jmakovicka.fintozzi.db.entities.Category
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.db.entities.CurrencyExchangeRate
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.Project
import dev.jmakovicka.fintozzi.db.entities.ProjectId
import dev.jmakovicka.fintozzi.db.entities.TransactionId
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.time.Instant

enum class BudgetSortOrder {
    DATE,
    NAME,
    AMOUNT,
}

data class BudgetWithRelations(
    val budget: Budget,
    val categoryIds: Set<CategoryId>,
    val projectIds: Set<ProjectId>,
)

data class BudgetTransactionMatch(
    val transactionId: TransactionId,
    val signedAmount: Long,
    val isIncomingLeg: Boolean,
)

data class BudgetComputedItem(
    val budget: Budget,
    val categoryIds: Set<CategoryId>,
    val projectIds: Set<ProjectId>,
    val effectiveCurrency: Currency?,
    val targetAccount: Account?,
    val isCurrencyScope: Boolean,
    val spent: Long,
    val balance: Long,
    val isSaving: Boolean,
    val isRecurring: Boolean,
    val progress: Float,
    val isOverBudget: Boolean,
    val isGoalReached: Boolean,
    val categoryTitles: List<String>,
    val projectTitles: List<String>,
)

object BudgetCalculator {

    fun filterBudgetsByPeriod(
        budgets: List<BudgetWithRelations>,
        period: BlotterPeriod?,
        today: LocalDate,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): List<BudgetWithRelations> {
        if (period == null) return budgets
        val dateRange = period.toDateRange(today)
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
                abs(it.budget.amount)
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
        val hasProjects = item.projectIds.isNotEmpty()
        val targetCurrencyId = budget.budgetCurrencyId
            ?: if (budget.budgetAccountId == null) budget.currencyId else null
        val targetAccountId = if (budget.budgetCurrencyId == null) budget.budgetAccountId else null

        val matches = ArrayList<BudgetTransactionMatch>()
        for (tx in transactions) {
            if (budget.startDate != null && tx.datetime < budget.startDate) continue
            if (budget.endDate != null && tx.datetime > budget.endDate) continue

            if (!matchesCategoryAndProject(
                    tx = tx,
                    hasCategories = hasCategories,
                    effectiveCategoryIds = effectiveCategoryIds,
                    hasProjects = hasProjects,
                    projectIds = item.projectIds,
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
            if (fromMatchesScope && (budget.includeCredit || tx.fromAmount < 0L)) {
                matches.add(
                    BudgetTransactionMatch(
                        transactionId = tx.id,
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
                if (toMatchesScope && (budget.includeCredit || tx.toAmount < 0L)) {
                    matches.add(
                        BudgetTransactionMatch(
                            transactionId = tx.id,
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
        projectsById: Map<ProjectId, Project>,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): BudgetComputedItem {
        val budget = item.budget
        val matches = matchTransactions(
            item = item,
            transactions = transactions,
            accountsById = accountsById,
            allCategories = allCategories,
        )
        val spent = matches.sumOf { it.signedAmount }
        val balance = budget.amount + spent
        val isSaving = budget.amount < 0L
        val targetAbs = abs(budget.amount)

        val progress = when {
            targetAbs == 0L -> 0f
            isSaving -> (spent.toFloat() / targetAbs.toFloat()).coerceIn(0f, 1f)
            else -> (balance.toFloat() / targetAbs.toFloat()).coerceIn(0f, 1f)
        }
        val isOverBudget = !isSaving && balance < 0L
        val isGoalReached = isSaving && targetAbs > 0L && balance >= 0L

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
            .mapNotNull { categoriesById[it]?.title?.trim()?.takeIf(String::isNotEmpty) }
            .sortedBy { it.lowercase() }
        val projectTitles = item.projectIds
            .mapNotNull { projectsById[it]?.title?.trim()?.takeIf(String::isNotEmpty) }
            .sortedBy { it.lowercase() }

        return BudgetComputedItem(
            budget = budget,
            categoryIds = item.categoryIds,
            projectIds = item.projectIds,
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
            projectTitles = projectTitles,
        )
    }

    fun computeBudgets(
        budgets: List<BudgetWithRelations>,
        transactions: List<BudgetTransactionSlice>,
        accounts: List<Account>,
        currencies: List<Currency>,
        categories: List<Category>,
        projects: List<Project>,
        period: BlotterPeriod?,
        sortOrder: BudgetSortOrder,
        today: LocalDate,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): List<BudgetComputedItem> {
        val filtered = filterBudgetsByPeriod(budgets, period, today, timeZone)
        if (filtered.isEmpty()) return emptyList()

        val accountsById = accounts.associateBy { it.id }
        val currenciesById = currencies.associateBy { it.id }
        val categoriesById = categories.associateBy { it.id }
        val projectsById = projects.associateBy { it.id }

        val computed = filtered.map { item ->
            computeBudget(
                item = item,
                transactions = transactions,
                accountsById = accountsById,
                currenciesById = currenciesById,
                allCategories = categories,
                categoriesById = categoriesById,
                projectsById = projectsById,
                timeZone = timeZone,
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
            val homeCurrency = resolveHomeCurrency(emptyList(), currencies)
            return if (homeCurrency != null) {
                CurrencyTotalsBreakdown(
                    entries = emptyList(),
                    homeTotal = HomeTotalSummary.Value(amount = 0L, currency = homeCurrency),
                )
            } else {
                CurrencyTotalsBreakdown.EMPTY
            }
        }

        val withCurrency = computedBudgets.filter { it.effectiveCurrency != null }
        val homeCurrency = resolveHomeCurrency(withCurrency.mapNotNull { it.effectiveCurrency }, currencies)
            ?: return CurrencyTotalsBreakdown.EMPTY

        if (withCurrency.isEmpty()) {
            return CurrencyTotalsBreakdown(
                entries = emptyList(),
                homeTotal = HomeTotalSummary.Value(amount = 0L, currency = homeCurrency),
            )
        }

        val latestRates = buildLatestRateMap(exchangeRates)
        val entries = withCurrency
            .groupBy { it.effectiveCurrency!!.id }
            .map { (currencyId, groupBudgets) ->
                val currency = currencies[currencyId]
                    ?: groupBudgets.first().effectiveCurrency
                    ?: CurrencyTotalsBreakdown.fallbackCurrency(currencyId)
                val nativeBalance = groupBudgets.sumOf { it.balance }
                val isHome = currencyId == homeCurrency.id
                if (isHome) {
                    CurrencyTotalEntry(
                        currency = currency,
                        amount = nativeBalance,
                        itemCount = groupBudgets.size,
                        isHomeCurrency = true,
                        convertedAmount = nativeBalance,
                        exchangeRate = null,
                    )
                } else {
                    val rate = findLatestRate(latestRates, currencyId, homeCurrency.id)
                    val convertedAmount = rate?.let { r ->
                        groupBudgets.sumOf { (it.balance * r).roundToLong() }
                    }
                    CurrencyTotalEntry(
                        currency = currency,
                        amount = nativeBalance,
                        itemCount = groupBudgets.size,
                        isHomeCurrency = false,
                        convertedAmount = convertedAmount,
                        exchangeRate = rate,
                    )
                }
            }
            .sortedWith(CurrencyTotalsBreakdown.ENTRY_COMPARATOR)

        val missingCurrencies = entries
            .filter { !it.isHomeCurrency && it.convertedAmount == null }
            .map { it.currency }

        val homeTotal = if (missingCurrencies.isNotEmpty()) {
            HomeTotalSummary.MissingExchangeRates(
                homeCurrency = homeCurrency,
                missingCurrencies = missingCurrencies,
            )
        } else {
            HomeTotalSummary.Value(
                amount = entries.sumOf { it.convertedAmount ?: 0L },
                currency = homeCurrency,
            )
        }

        return CurrencyTotalsBreakdown(
            entries = entries,
            homeTotal = homeTotal,
        )
    }

    private fun matchesCategoryAndProject(
        tx: BudgetTransactionSlice,
        hasCategories: Boolean,
        effectiveCategoryIds: Set<CategoryId>,
        hasProjects: Boolean,
        projectIds: Set<ProjectId>,
        easeConditions: Boolean,
    ): Boolean {
        val matchesCategory = tx.categoryId != null && tx.categoryId in effectiveCategoryIds
        val matchesProject = tx.projectId != null && tx.projectId in projectIds
        return when {
            hasCategories && hasProjects -> {
                if (easeConditions) matchesCategory || matchesProject else matchesCategory && matchesProject
            }
            hasCategories -> matchesCategory
            hasProjects -> matchesProject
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

    private fun resolveHomeCurrency(
        budgetCurrencies: List<Currency>,
        currencies: Map<CurrencyId, Currency>,
    ): Currency? {
        val defaultCurrency = currencies.values
            .filter { it.isDefault }
            .minWithOrNull(compareBy<Currency> { it.sortOrder }.thenBy { it.id.value })
        if (defaultCurrency != null) return defaultCurrency

        val distinctBudgetCurrencies = budgetCurrencies.distinctBy { it.id }
        if (distinctBudgetCurrencies.size == 1) {
            return distinctBudgetCurrencies.first()
        }

        return currencies.values
            .minWithOrNull(compareBy<Currency> { it.sortOrder }.thenBy { it.id.value })
    }

    private fun buildLatestRateMap(
        exchangeRates: List<CurrencyExchangeRate>,
    ): Map<Pair<CurrencyId, CurrencyId>, CurrencyExchangeRate> {
        val latest = HashMap<Pair<CurrencyId, CurrencyId>, CurrencyExchangeRate>()
        for (rate in exchangeRates) {
            val key = rate.fromCurrencyId to rate.toCurrencyId
            val existing = latest[key]
            if (existing == null || rate.rateDate > existing.rateDate) {
                latest[key] = rate
            }
        }
        return latest
    }

    private fun findLatestRate(
        latestRates: Map<Pair<CurrencyId, CurrencyId>, CurrencyExchangeRate>,
        from: CurrencyId,
        to: CurrencyId,
    ): Double? {
        val direct = latestRates[from to to]?.takeIf { it.rate.isFinite() && it.rate > 0.0 }
        val inverse = latestRates[to to from]?.takeIf { it.rate.isFinite() && it.rate > 0.0 }

        return when {
            direct != null && inverse != null -> {
                if (direct.rateDate >= inverse.rateDate) direct.rate else 1.0 / inverse.rate
            }
            direct != null -> direct.rate
            inverse != null -> 1.0 / inverse.rate
            else -> null
        }
    }
}
