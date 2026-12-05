package dev.jmakovicka.fintozzi

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewScreenSizes
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import androidx.navigation3.ui.defaultPopTransitionSpec
import dagger.hilt.android.AndroidEntryPoint
import dev.jmakovicka.fintozzi.data.notification.FintozziNotificationListenerService
import dev.jmakovicka.fintozzi.data.preferences.AppPreferencesStore
import dev.jmakovicka.fintozzi.data.preferences.AutoBackupFailureNotice
import dev.jmakovicka.fintozzi.data.preferences.AutoBackupStartupNotice
import dev.jmakovicka.fintozzi.data.scheduled.ScheduledNotificationDeepLink
import dev.jmakovicka.fintozzi.ui.account.api.AccountNavKey
import dev.jmakovicka.fintozzi.ui.blotter.api.BlotterNavKey
import dev.jmakovicka.fintozzi.ui.budgets.api.BudgetsNavKey
import dev.jmakovicka.fintozzi.ui.menu.api.MenuNavKey
import dev.jmakovicka.fintozzi.ui.navigation.EntryProviderInstaller
import dev.jmakovicka.fintozzi.ui.navigation.NavigationSuiteNavKey
import dev.jmakovicka.fintozzi.ui.navigation.Navigator
import dev.jmakovicka.fintozzi.ui.navigation.TopNavKey
import dev.jmakovicka.fintozzi.ui.navigation.rememberNavigationState
import dev.jmakovicka.fintozzi.ui.preferences.api.PreferencesNavKey
import dev.jmakovicka.fintozzi.ui.reports.api.ReportsNavKey
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import kotlinx.coroutines.CancellationException
import java.time.Instant as JavaInstant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import javax.inject.Inject

internal val TOP_LEVEL_ROUTES: List<TopNavKey> = listOf(
    AccountNavKey,
    BlotterNavKey,
    BudgetsNavKey,
    ReportsNavKey,
    MenuNavKey,
)

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var entryBuilders: Set<@JvmSuppressWildcards EntryProviderInstaller>

    @Inject
    lateinit var appPreferencesStore: AppPreferencesStore

    private val pendingDeepLink = mutableStateOf<NavKey?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            pendingDeepLink.value = resolveDeepLink(intent)
            FintozziNotificationListenerService.requestRebindIfGranted(this)
        }
        enableEdgeToEdge()
        setContent {
            FintozziTheme {
                FintozziApp(
                    entryBuilders = entryBuilders,
                    appPreferencesStore = appPreferencesStore,
                    pendingDeepLink = pendingDeepLink.value,
                    onDeepLinkConsumed = { pendingDeepLink.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        resolveDeepLink(intent)?.let { target ->
            pendingDeepLink.value = target
        }
    }

    private fun resolveDeepLink(intent: Intent?): NavKey? =
        LauncherShortcutDeepLink.resolveNavKey(intent)
            ?: ScheduledNotificationDeepLink.resolveNavKey(intent)
}

@Composable
fun FintozziApp(
    entryBuilders: Set<@JvmSuppressWildcards EntryProviderInstaller>,
    appPreferencesStore: AppPreferencesStore? = null,
    pendingDeepLink: NavKey? = null,
    onDeepLinkConsumed: () -> Unit = {},
) {
    val navigationState = rememberNavigationState(
        startRoute = AccountNavKey,
        topLevelRoutes = TOP_LEVEL_ROUTES,
    )
    val navigator = remember(navigationState) { Navigator(navigationState) }
    val entryProvider = remember(entryBuilders, navigator) {
        entryProvider {
            entryBuilders.forEach { builder -> builder(navigator) }
        }
    }
    var startupNotice by rememberSaveable(stateSaver = AutoBackupStartupNoticeSaver) {
        mutableStateOf<AutoBackupStartupNotice>(AutoBackupStartupNotice.None)
    }
    var hasEvaluatedStartupNotice by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(pendingDeepLink) {
        if (pendingDeepLink != null) {
            navigator.navigate(pendingDeepLink)
            onDeepLinkConsumed()
        }
    }

    LaunchedEffect(appPreferencesStore) {
        if (appPreferencesStore != null && !hasEvaluatedStartupNotice) {
            try {
                startupNotice = appPreferencesStore.evaluateAndConsumeStartupNotice()
                hasEvaluatedStartupNotice = true
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                hasEvaluatedStartupNotice = true
                // Non-critical startup check
            }
        }
    }

    FintozziApp(entryProvider = entryProvider, navigator = navigator)

    AutoBackupStartupNoticeDialog(
        notice = startupNotice,
        onOpenSettings = {
            startupNotice = AutoBackupStartupNotice.None
            navigator.navigate(PreferencesNavKey)
        },
        onDismiss = {
            startupNotice = AutoBackupStartupNotice.None
        },
    )
}

private val AutoBackupStartupNoticeSaver = listSaver<AutoBackupStartupNotice, Any>(
    save = { notice ->
        when (notice) {
            AutoBackupStartupNotice.None -> listOf("none")
            AutoBackupStartupNotice.EnableReminder -> listOf("reminder")
            is AutoBackupStartupNotice.LastRunFailed -> listOf(
                "failed",
                notice.notice.errorMessage,
                notice.notice.timestampMillis,
            )
        }
    },
    restore = { saved ->
        when (saved.firstOrNull() as? String) {
            "reminder" -> AutoBackupStartupNotice.EnableReminder
            "failed" -> AutoBackupStartupNotice.LastRunFailed(
                AutoBackupFailureNotice(
                    errorMessage = saved.getOrNull(1) as? String ?: "",
                    timestampMillis = saved.getOrNull(2) as? Long ?: 0L,
                ),
            )
            else -> AutoBackupStartupNotice.None
        }
    },
)

@Composable
private fun AutoBackupStartupNoticeDialog(
    notice: AutoBackupStartupNotice,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    when (notice) {
        AutoBackupStartupNotice.None -> Unit
        AutoBackupStartupNotice.EnableReminder -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(stringResource(R.string.auto_backup_reminder_dialog_title)) },
                text = { Text(stringResource(R.string.auto_backup_reminder_dialog_message)) },
                confirmButton = {
                    TextButton(onClick = onOpenSettings) {
                        Text(stringResource(R.string.auto_backup_dialog_open_settings))
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.action_ok))
                    }
                },
            )
        }
        is AutoBackupStartupNotice.LastRunFailed -> {
            val locale = LocalLocale.current.platformLocale
            val formattedTime = remember(notice.notice.timestampMillis, locale) {
                DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                    .withLocale(locale)
                    .format(
                        JavaInstant.ofEpochMilli(notice.notice.timestampMillis)
                            .atZone(ZoneId.systemDefault()),
                    )
            }
            val detail = notice.notice.errorMessage.ifBlank {
                stringResource(R.string.backup_restore_unknown_error)
            }
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(stringResource(R.string.auto_backup_failed_dialog_title)) },
                text = {
                    Text(
                        stringResource(
                            R.string.auto_backup_failed_dialog_message,
                            formattedTime,
                            detail,
                        ),
                    )
                },
                confirmButton = {
                    TextButton(onClick = onOpenSettings) {
                        Text(stringResource(R.string.auto_backup_dialog_open_settings))
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.action_ok))
                    }
                },
            )
        }
    }
}

@Composable
fun FintozziApp(
    entryProvider: (NavKey) -> NavEntry<NavKey>,
    navigator: Navigator,
) {
    val currentScreen = navigator.state.currentKey
    val showNavigationSuite = currentScreen is NavigationSuiteNavKey
    val adaptiveLayoutType = NavigationSuiteScaffoldDefaults.navigationSuiteType(
        currentWindowAdaptiveInfoV2()
    )
    val effectiveLayoutType = if (showNavigationSuite) {
        adaptiveLayoutType
    } else {
        NavigationSuiteType.None
    }

    val popTransitionSpec = remember { defaultPopTransitionSpec<NavKey>() }

    NavigationSuiteScaffold(
        navigationSuiteType = effectiveLayoutType,
        navigationItems = {
            if (showNavigationSuite) {
                TOP_LEVEL_ROUTES.forEach { route ->
                    val destination = route.destination
                    NavigationSuiteItem(
                        navigationSuiteType = effectiveLayoutType,
                        icon = {
                            Icon(
                                destination.icon,
                                contentDescription = null,
                            )
                        },
                        label = { Text(stringResource(destination.labelRes)) },
                        selected = currentScreen is TopNavKey && route == navigator.state.topLevelRoute,
                        onClick = { navigator.navigate(route) },
                    )
                }
            }
        },
    ) {
        Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
            NavDisplay(
                entries = navigator.state.toDecoratedEntries(entryProvider),
                onBack = navigator::navigateBack,
                popTransitionSpec = popTransitionSpec,
                predictivePopTransitionSpec = { popTransitionSpec() },
                modifier = Modifier
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding),
            )
        }
    }
}

@PreviewScreenSizes
@Composable
fun FintozziAppPreview() {
    FintozziTheme {
        val navigationState = rememberNavigationState(
            startRoute = AccountNavKey,
            topLevelRoutes = TOP_LEVEL_ROUTES,
        )
        val navigator = remember(navigationState) { Navigator(navigationState) }
        val previewEntryProvider: (NavKey) -> NavEntry<NavKey> = remember {
            entryProvider {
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
        }
        FintozziApp(previewEntryProvider, navigator)
    }
}
