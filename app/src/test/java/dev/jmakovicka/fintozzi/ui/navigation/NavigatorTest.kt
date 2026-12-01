package dev.jmakovicka.fintozzi.ui.navigation

import androidx.compose.runtime.mutableStateOf
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import dev.jmakovicka.fintozzi.ui.account.api.AccountNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.AccountBlotterNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.BlotterNavKey
import dev.jmakovicka.fintozzi.ui.menu.api.MenuNavKey
import dev.jmakovicka.fintozzi.ui.menu.api.PreferencesList
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NavigatorTest {

    private fun createNavigator(): Navigator {
        val topLevelRoutes: List<TopNavKey> = listOf(AccountNavKey, BlotterNavKey, MenuNavKey)
        val state = NavigationState(
            startRoute = AccountNavKey,
            selectedDestination = mutableStateOf(AccountNavKey.destination),
            backStacks = topLevelRoutes.associateWith { NavBackStack<NavKey>(it) },
        )
        return Navigator(state)
    }

    @Test
    fun `switching top level tabs does not grow back stacks`() {
        val navigator = createNavigator()

        navigator.navigate(BlotterNavKey)
        navigator.navigate(MenuNavKey)
        navigator.navigate(AccountNavKey)
        navigator.navigate(BlotterNavKey)

        assertEquals(BlotterNavKey, navigator.state.topLevelRoute)
        assertEquals(BlotterNavKey, navigator.state.currentKey)
        assertEquals(1, navigator.state.backStacks[AccountNavKey]?.size)
        assertEquals(1, navigator.state.backStacks[BlotterNavKey]?.size)
        assertEquals(1, navigator.state.backStacks[MenuNavKey]?.size)
    }

    @Test
    fun `pushing sub-route adds to active tab stack and preserves across tab switches`() {
        val navigator = createNavigator()

        navigator.navigate(MenuNavKey)
        navigator.navigate(PreferencesList)
        assertEquals(PreferencesList, navigator.state.currentKey)

        navigator.navigate(BlotterNavKey)
        assertEquals(BlotterNavKey, navigator.state.currentKey)

        navigator.navigate(MenuNavKey)
        assertEquals(PreferencesList, navigator.state.currentKey)
    }

    @Test
    fun `navigateBack pops sub-route then returns to start route`() {
        val navigator = createNavigator()

        navigator.navigate(MenuNavKey)
        navigator.navigate(PreferencesList)

        navigator.navigateBack()
        assertEquals(MenuNavKey, navigator.state.currentKey)
        assertEquals(MenuNavKey, navigator.state.topLevelRoute)

        navigator.navigateBack()
        assertEquals(AccountNavKey, navigator.state.currentKey)
        assertEquals(AccountNavKey, navigator.state.topLevelRoute)
    }

    @Test
    fun `reselecting active top level tab pops its stack to root`() {
        val navigator = createNavigator()

        navigator.navigate(MenuNavKey)
        navigator.navigate(PreferencesList)
        assertEquals(2, navigator.state.backStacks[MenuNavKey]?.size)

        navigator.navigate(MenuNavKey)
        assertEquals(1, navigator.state.backStacks[MenuNavKey]?.size)
        assertEquals(MenuNavKey, navigator.state.currentKey)
    }

    @Test
    fun `account blotter keeps navigation suite visible without highlighting any top-level tab`() {
        val navigator = createNavigator()
        val accountBlotter = AccountBlotterNavKey(accountId = 42L, accountTitle = "Wallet")

        navigator.navigate(accountBlotter)

        val current = navigator.state.currentKey
        assertEquals(accountBlotter, current)
        assertTrue(current is NavigationSuiteNavKey)
        assertFalse(current is TopNavKey)

        // Switching to main Blotter highlights Blotter tab without popping Account stack
        navigator.navigate(BlotterNavKey)
        assertEquals(BlotterNavKey, navigator.state.currentKey)
        assertTrue(navigator.state.currentKey is TopNavKey)

        // Navigating back from account blotter returns to Accounts
        navigator.navigate(AccountNavKey)
        assertEquals(accountBlotter, navigator.state.currentKey)
        navigator.navigateBack()
        assertEquals(AccountNavKey, navigator.state.currentKey)
    }

    @Test
    fun `navigating to the same sub-route twice does not duplicate stack entry`() {
        val navigator = createNavigator()
        val accountBlotter = AccountBlotterNavKey(accountId = 7L, accountTitle = "Bank")

        navigator.navigate(accountBlotter)
        navigator.navigate(accountBlotter)

        assertEquals(2, navigator.state.backStacks[AccountNavKey]?.size)
    }

    @Test
    fun `setResult peekResult consumeResult and clearResult manage keyed navigation results`() {
        val navigator = createNavigator()

        assertNull(navigator.peekResult("payee"))
        assertNull(navigator.consumeResult("payee"))

        navigator.setResult("payee", 42L)
        navigator.setResult("category", 99L)

        assertEquals(42L, navigator.peekResult("payee"))
        assertEquals(42L, navigator.consumeResult("payee"))
        assertNull(navigator.peekResult("payee"))
        assertNull(navigator.consumeResult("payee"))

        assertEquals(99L, navigator.peekResult("category"))
        navigator.clearResult("category")
        assertNull(navigator.peekResult("category"))
    }
}
