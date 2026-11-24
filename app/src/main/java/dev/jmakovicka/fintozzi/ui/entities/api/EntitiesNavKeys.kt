package dev.jmakovicka.fintozzi.ui.entities.api

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data object EntitiesNavKey : NavKey

@Serializable
data object CurrencyListNavKey : NavKey

@Serializable
data class CurrencyEditNavKey(
    val currencyId: Long? = null,
) : NavKey
