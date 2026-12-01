package dev.jmakovicka.fintozzi.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator

private val NavResultsSaver = listSaver<SnapshotStateMap<String, Long>, Any>(
    save = { map ->
        buildList(map.size * 2) {
            for ((key, value) in map) {
                add(key)
                add(value)
            }
        }
    },
    restore = { list ->
        mutableStateMapOf<String, Long>().apply {
            var index = 0
            while (index + 1 < list.size) {
                val key = list[index] as? String
                val value = list[index + 1] as? Long
                if (key != null && value != null) {
                    put(key, value)
                }
                index += 2
            }
        }
    },
)

@Composable
fun rememberNavigationState(
    startRoute: TopNavKey,
    topLevelRoutes: List<TopNavKey>,
): NavigationState {
    val selectedDestination = rememberSaveable(startRoute) {
        mutableStateOf(startRoute.destination)
    }
    val backStacks = topLevelRoutes.associateWith { key -> rememberNavBackStack(key) }
    val results = rememberSaveable(saver = NavResultsSaver) {
        mutableStateMapOf<String, Long>()
    }

    return remember(startRoute, topLevelRoutes) {
        NavigationState(
            startRoute = startRoute,
            selectedDestination = selectedDestination,
            backStacks = backStacks,
            results = results,
        )
    }
}

class NavigationState(
    val startRoute: TopNavKey,
    private val selectedDestination: MutableState<AppDestination>,
    val backStacks: Map<TopNavKey, NavBackStack<NavKey>>,
    val results: SnapshotStateMap<String, Long> = mutableStateMapOf(),
) {
    private val routesByDestination: Map<AppDestination, TopNavKey> =
        backStacks.keys.associateBy { it.destination }

    var topLevelRoute: TopNavKey
        get() = routesByDestination[selectedDestination.value] ?: startRoute
        set(value) {
            selectedDestination.value = value.destination
        }

    val currentKey: NavKey?
        get() = backStacks[topLevelRoute]?.lastOrNull()

    @Composable
    fun toDecoratedEntries(
        entryProvider: (NavKey) -> NavEntry<NavKey>,
    ): List<NavEntry<NavKey>> {
        val decoratedEntries = backStacks.mapValues { (_, stack) ->
            val decorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator<NavKey>(),
                rememberViewModelStoreNavEntryDecorator<NavKey>(),
            )
            rememberDecoratedNavEntries(
                backStack = stack,
                entryDecorators = decorators,
                entryProvider = entryProvider,
            )
        }

        return getTopLevelRoutesInUse().flatMap { decoratedEntries[it].orEmpty() }
    }

    private fun getTopLevelRoutesInUse(): List<TopNavKey> =
        if (topLevelRoute == startRoute) {
            listOf(startRoute)
        } else {
            listOf(startRoute, topLevelRoute)
        }
}
