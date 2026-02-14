package dev.jmakovicka.fintozzi

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewScreenSizes
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import dagger.hilt.android.AndroidEntryPoint
import dev.jmakovicka.fintozzi.ui.TopNavKey
import dev.jmakovicka.fintozzi.ui.TopNavKey.Companion.AppDestination
import dev.jmakovicka.fintozzi.ui.account.api.AccountNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.BlotterNavKey
import dev.jmakovicka.fintozzi.ui.budgets.api.BudgetsNavKey
import dev.jmakovicka.fintozzi.ui.menu.api.MenuNavKey
import dev.jmakovicka.fintozzi.ui.reports.api.ReportsNavKey
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var entryBuilders: Set<@JvmSuppressWildcards EntryProviderScope<NavKey>.() -> Unit>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FintozziTheme {
                FintozziApp(entryBuilders)
            }
        }
    }
}

@Composable
fun FintozziApp(
    entryBuilders: Set<@JvmSuppressWildcards EntryProviderScope<NavKey>.() -> Unit>
) {
    val entryProvider = entryProvider { entryBuilders.forEach { builder -> builder() } }
    FintozziApp(entryProvider = entryProvider)
}

@Composable
fun FintozziApp(
    entryProvider: (NavKey) -> NavEntry<NavKey>
) {
    val backStack = remember {
        mutableStateListOf<NavKey>(AccountNavKey)
    }

    val currentScreen = backStack.lastOrNull()

    NavigationSuiteScaffold(
        layoutType = when (currentScreen) {
            // show the navigation bar for top screens
            is TopNavKey -> NavigationSuiteType.NavigationBar
            // hide it elsewhere
            else -> NavigationSuiteType.None
        },
        navigationSuiteItems = {
            when (currentScreen) {
                // show the navigation bar for top screens
                is TopNavKey -> {
                    AppDestination.entries.forEach {
                        item(
                            icon = {
                                Icon(
                                    it.icon,
                                    contentDescription = it.label
                                )
                            },
                            label = { Text(it.label) },
                            selected = it == currentScreen.destination,
                            onClick = {
                                when (it) {
                                    AppDestination.ACCOUNTS -> backStack.add(
                                        AccountNavKey
                                    )

                                    AppDestination.BLOTTER -> backStack.add(
                                        BlotterNavKey
                                    )

                                    AppDestination.BUDGETS -> backStack.add(
                                        BudgetsNavKey
                                    )

                                    AppDestination.REPORTS -> backStack.add(
                                        ReportsNavKey
                                    )

                                    AppDestination.MENU -> backStack.add(
                                        MenuNavKey
                                    )
                                }
                            }
                        )
                    }
                }
            }
        }
    ) {
        Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
            NavDisplay(
                backStack = backStack,
                onBack = {
                    if (backStack.size > 1) {
                        backStack.removeLastOrNull()
                    }
                },
                modifier = Modifier.padding(innerPadding),
                entryProvider = entryProvider
            )
        }
    }
}

@PreviewScreenSizes
@Composable
fun FintozziAppPreview() {
    FintozziTheme {
        // Create a dummy entry provider for the preview
        val previewEntryProvider: (NavKey) -> NavEntry<NavKey> = entryProvider {
            entry<AccountNavKey> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "Preview of Account Screen")
                }
            }
            entry<BlotterNavKey> {
                Box(
                    Modifier.fillMaxSize(),
                    Alignment.Center
                ) { Text("Blotter Preview") }
            }
            entry<BudgetsNavKey> {
                Box(
                    Modifier.fillMaxSize(),
                    Alignment.Center
                ) { Text("Budgets Preview") }
            }
            entry<ReportsNavKey> {
                Box(
                    Modifier.fillMaxSize(),
                    Alignment.Center
                ) { Text("Reports Preview") }
            }
            entry<MenuNavKey> {
                Box(
                    Modifier.fillMaxSize(),
                    Alignment.Center
                ) { Text("Menu Preview") }
            }

        }
        FintozziApp(entryProvider = previewEntryProvider)
    }
}