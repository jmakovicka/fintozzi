package dev.jmakovicka.fintozzi.ui.entities.api

import androidx.navigation3.runtime.NavKey
import dev.jmakovicka.fintozzi.db.entities.CategoryType
import kotlinx.serialization.Serializable

@Serializable
data object EntitiesNavKey : NavKey

@Serializable
data object CurrencyListNavKey : NavKey

@Serializable
data class CurrencyEditNavKey(
    val currencyId: Long? = null,
) : NavKey

@Serializable
data object ExchangeRateListNavKey : NavKey

@Serializable
data class ExchangeRateEditNavKey(
    val fromCurrencyId: Long,
    val toCurrencyId: Long,
    val rateDateIso: String? = null,
) : NavKey

@Serializable
data object AttributeListNavKey : NavKey

@Serializable
data class AttributeEditNavKey(
    val attributeId: Long? = null,
) : NavKey

@Serializable
data object CategoryListNavKey : NavKey

@Serializable
data class CategoryEditNavKey(
    val categoryId: Long? = null,
    val initialParentId: Long? = null,
    val initialType: CategoryType? = null,
    val initialTitle: String? = null,
    val resultKey: String? = null,
) : NavKey

@Serializable
data object PayeeListNavKey : NavKey

@Serializable
data class PayeeEditNavKey(
    val payeeId: Long? = null,
    val initialTitle: String? = null,
    val resultKey: String? = null,
) : NavKey

@Serializable
data object TagListNavKey : NavKey

@Serializable
data class TagEditNavKey(
    val tagId: Long? = null,
) : NavKey

@Serializable
data object NotificationTemplateListNavKey : NavKey

@Serializable
data class NotificationTemplateEditNavKey(
    val templateId: Long? = null,
    val initialSender: String? = null,
    val initialSampleBody: String? = null,
    val initialMatchGroupSummary: Boolean = false,
) : NavKey

@Serializable
data object ActiveNotificationsNavKey : NavKey
