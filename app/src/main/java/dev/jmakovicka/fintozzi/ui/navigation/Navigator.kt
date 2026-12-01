package dev.jmakovicka.fintozzi.ui.navigation

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

typealias EntryProviderInstaller = EntryProviderScope<NavKey>.(Navigator) -> Unit

class Navigator(val state: NavigationState) {
    private val _reselectEvents = MutableSharedFlow<TopNavKey>(extraBufferCapacity = 1)
    val reselectEvents = _reselectEvents.asSharedFlow()

    fun navigate(navKey: NavKey) {
        if (navKey is TopNavKey && navKey in state.backStacks) {
            if (state.topLevelRoute == navKey) {
                onReselect(navKey)
            } else {
                state.topLevelRoute = navKey
            }
        } else {
            val stack = state.backStacks[state.topLevelRoute]
            if (stack != null && stack.lastOrNull() != navKey) {
                stack.add(navKey)
            }
        }
    }

    fun onReselect(route: TopNavKey) {
        val stack = state.backStacks[route] ?: return
        while (stack.size > 1) {
            stack.removeAt(stack.lastIndex)
        }
        _reselectEvents.tryEmit(route)
    }

    fun navigateBack() {
        val currentStack = state.backStacks[state.topLevelRoute]
            ?: error("Stack for ${state.topLevelRoute} not found")
        if (currentStack.size > 1) {
            currentStack.removeAt(currentStack.lastIndex)
        } else if (state.topLevelRoute != state.startRoute) {
            state.topLevelRoute = state.startRoute
        }
    }

    fun setResult(key: String, value: Long) {
        state.results[key] = value
    }

    fun peekResult(key: String): Long? = state.results[key]

    fun consumeResult(key: String): Long? = state.results.remove(key)

    fun clearResult(key: String) {
        state.results.remove(key)
    }
}
