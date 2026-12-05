package dev.jmakovicka.fintozzi.data.blotter

import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.CategoryId
import dev.jmakovicka.fintozzi.db.entities.CurrencyId
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.db.entities.TagId
import dev.jmakovicka.fintozzi.db.entities.TransactionStatus
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/**
 * Flat, `kotlinx.serialization`-friendly representation of [BlotterFilterCriteria] shared across
 * Navigation 3 keys and persisted report filter preferences.
 */
@Serializable
data class SerializedBlotterFilter(
    val periodPreset: PeriodPreset? = null,
    val customStartDateIso: String? = null,
    val customEndDateIso: String? = null,
    val accountId: Long? = null,
    val currencyId: Long? = null,
    val categoryIds: List<Long> = emptyList(),
    val includeSubCategories: Boolean = true,
    val includeNoCategory: Boolean = false,
    val payeeIds: List<Long> = emptyList(),
    val includeNoPayee: Boolean = false,
    val tagIds: List<Long> = emptyList(),
    val noteQuery: String? = null,
    val statuses: List<TransactionStatus> = emptyList(),
    val sortOrder: BlotterSortOrder = BlotterSortOrder.NEWER_TO_OLDER,
    val reportsOnly: Boolean = false,
) {
    fun toFilterCriteria(): BlotterFilterCriteria {
        val period = when {
            periodPreset != null && periodPreset != PeriodPreset.CUSTOM -> {
                BlotterPeriod.Preset(periodPreset)
            }
            customStartDateIso != null && customEndDateIso != null -> {
                try {
                    BlotterPeriod.Custom(
                        startDate = LocalDate.parse(customStartDateIso),
                        endDate = LocalDate.parse(customEndDateIso),
                    )
                } catch (_: IllegalArgumentException) {
                    null
                }
            }
            else -> null
        }

        return BlotterFilterCriteria(
            period = period,
            accountId = accountId?.let(::AccountId),
            currencyId = currencyId?.let(::CurrencyId),
            categoryIds = categoryIds.map(::CategoryId).toSet(),
            includeSubCategories = includeSubCategories,
            includeNoCategory = includeNoCategory,
            payeeIds = payeeIds.map(::PayeeId).toSet(),
            includeNoPayee = includeNoPayee,
            tagIds = tagIds.map(::TagId).toSet(),
            noteQuery = noteQuery,
            statuses = statuses.toSet(),
            sortOrder = sortOrder,
            reportsOnly = reportsOnly,
        )
    }

    companion object {
        fun from(criteria: BlotterFilterCriteria): SerializedBlotterFilter {
            val preset = (criteria.period as? BlotterPeriod.Preset)?.preset
            val custom = criteria.period as? BlotterPeriod.Custom
            return SerializedBlotterFilter(
                periodPreset = preset,
                customStartDateIso = custom?.startDate?.toString(),
                customEndDateIso = custom?.endDate?.toString(),
                accountId = criteria.accountId?.value,
                currencyId = criteria.currencyId?.value,
                categoryIds = criteria.categoryIds.map { it.value }.sorted(),
                includeSubCategories = criteria.includeSubCategories,
                includeNoCategory = criteria.includeNoCategory,
                payeeIds = criteria.payeeIds.map { it.value }.sorted(),
                includeNoPayee = criteria.includeNoPayee,
                tagIds = criteria.tagIds.map { it.value }.sorted(),
                noteQuery = criteria.normalizedNoteQuery,
                statuses = criteria.statuses.sortedBy { it.ordinal },
                sortOrder = criteria.sortOrder,
                reportsOnly = criteria.reportsOnly,
            )
        }
    }
}
