package dev.jmakovicka.fintozzi.ui.entities.impl

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.notification.CapturedNotification
import dev.jmakovicka.fintozzi.data.notification.FintozziNotificationListenerService
import dev.jmakovicka.fintozzi.data.notification.NotificationCache
import dev.jmakovicka.fintozzi.data.notification.specialization.NotificationSpecializationRegistry
import dev.jmakovicka.fintozzi.ui.common.EmptyStatePlaceholder
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant as JavaInstant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import javax.inject.Inject

@Immutable
internal data class ActiveNotificationUiItem(
    val notification: CapturedNotification,
    @param:StringRes val matchedSpecializationTitleRes: Int? = null,
)

@HiltViewModel
internal class ActiveNotificationsViewModel @Inject constructor(
    notificationCache: NotificationCache,
    private val specializationRegistry: NotificationSpecializationRegistry,
) : ViewModel() {
    val items: StateFlow<List<ActiveNotificationUiItem>> = notificationCache.notifications
        .map { list ->
            list.map { notification ->
                val matchedSpec = specializationRegistry
                    .matchingPackage(notification.packageName)
                    .firstOrNull { spec ->
                        (!notification.isGroupSummary || spec.supportsGroupSummary) &&
                            spec.parse(notification) != null
                    }
                ActiveNotificationUiItem(
                    notification = notification,
                    matchedSpecializationTitleRes = matchedSpec?.titleRes,
                )
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )
}

@Composable
internal fun ActiveNotificationsScreen(
    onNavigateBack: () -> Unit,
    onCreateTemplate: (CapturedNotification) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ActiveNotificationsViewModel = hiltViewModel(),
) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var isAccessGranted by remember {
        mutableStateOf(FintozziNotificationListenerService.isAccessGranted(context))
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val granted = FintozziNotificationListenerService.isAccessGranted(context)
        isAccessGranted = granted
        if (granted) {
            FintozziNotificationListenerService.requestRebindIfGranted(context)
        }
    }

    fun copyToClipboard(label: String, text: String) {
        val manager = context.getSystemService(ClipboardManager::class.java)
        manager?.setPrimaryClip(ClipData.newPlainText(label, text))
        coroutineScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(resources.getString(R.string.active_notifications_copied))
        }
    }

    ActiveNotificationsScreenContent(
        items = items,
        isAccessGranted = isAccessGranted,
        snackbarHostState = snackbarHostState,
        onNavigateBack = onNavigateBack,
        onOpenNotificationSettings = {
            try {
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            } catch (_: Exception) {
            }
        },
        onCreateTemplate = onCreateTemplate,
        onCopyBody = { notif -> copyToClipboard("notification_body", notif.body) },
        onCopyPackage = { notif -> copyToClipboard("notification_package", notif.packageName) },
        modifier = modifier,
    )
}

@Composable
internal fun ActiveNotificationsScreenContent(
    items: List<ActiveNotificationUiItem>,
    isAccessGranted: Boolean,
    snackbarHostState: SnackbarHostState,
    onNavigateBack: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onCreateTemplate: (CapturedNotification) -> Unit,
    onCopyBody: (CapturedNotification) -> Unit,
    onCopyPackage: (CapturedNotification) -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalLocale.current.platformLocale
    val timeFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT, FormatStyle.SHORT)
            .withLocale(locale)
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.entities_navigate_back),
                    )
                }
            },
            title = {
                Text(
                    text = stringResource(R.string.active_notifications_title),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            windowInsets = WindowInsets(0),
        )

        HorizontalDivider(
            thickness = Dp.Hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            when {
                !isAccessGranted -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        EmptyStatePlaceholder(
                            icon = Icons.Default.NotificationsOff,
                            title = stringResource(R.string.notification_templates_access_banner_title),
                            subtitle = stringResource(R.string.notification_templates_access_banner_body),
                            action = {
                                Button(onClick = onOpenNotificationSettings) {
                                    Text(stringResource(R.string.notification_templates_access_grant_action))
                                }
                            },
                        )
                    }
                }

                items.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        EmptyStatePlaceholder(
                            icon = Icons.Default.NotificationsNone,
                            title = stringResource(R.string.active_notifications_empty_title),
                            subtitle = stringResource(R.string.active_notifications_empty_subtitle),
                        )
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(
                            items = items,
                            key = { it.notification.key },
                        ) { item ->
                            val notification = item.notification
                            val formattedTime = remember(notification.postTimeMillis, timeFormatter) {
                                timeFormatter.format(
                                    JavaInstant.ofEpochMilli(notification.postTimeMillis)
                                        .atZone(ZoneId.systemDefault()),
                                )
                            }
                            ActiveNotificationCard(
                                notification = notification,
                                matchedSpecializationTitleRes = item.matchedSpecializationTitleRes,
                                formattedTime = formattedTime,
                                onCreateTemplate = { onCreateTemplate(notification) },
                                onCopyBody = { onCopyBody(notification) },
                                onCopyPackage = { onCopyPackage(notification) },
                            )
                        }
                    }
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveNotificationCard(
    notification: CapturedNotification,
    @StringRes matchedSpecializationTitleRes: Int?,
    formattedTime: String,
    onCreateTemplate: () -> Unit,
    onCopyBody: () -> Unit,
    onCopyPackage: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(Dp.Hairline, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Text(
                    text = notification.title.ifBlank { notification.packageName },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = formattedTime,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = notification.packageName,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.primary,
                )
                if (matchedSpecializationTitleRes != null) {
                    Text(
                        text = stringResource(
                            R.string.active_notifications_specialization_badge,
                            stringResource(matchedSpecializationTitleRes),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier
                            .background(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(6.dp),
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                if (notification.isGroupSummary) {
                    Text(
                        text = stringResource(R.string.notification_templates_badge_group_summary),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier
                            .background(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(6.dp),
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Text(
                    text = notification.body,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(10.dp),
                )
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FilledTonalButton(
                    onClick = onCreateTemplate,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.active_notifications_create_template),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }

                TextButton(
                    onClick = onCopyBody,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.active_notifications_copy_body),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }

                TextButton(
                    onClick = onCopyPackage,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.active_notifications_copy_package),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ActiveNotificationsPreview() {
    FintozziTheme {
        Surface {
            ActiveNotificationsScreenContent(
                items = listOf(
                    ActiveNotificationUiItem(
                        notification = CapturedNotification(
                            key = "0|com.google.android.apps.walletnfcrel|1|null|10001",
                            packageName = "com.google.android.apps.walletnfcrel",
                            title = "COFFEE SHOP",
                            text = "EUR14.50 with Visa •••• 4821",
                            body = "COFFEE SHOP EUR14.50 with Visa •••• 4821",
                            isGroupSummary = false,
                            postTimeMillis = 1_770_000_000_000L,
                        ),
                        matchedSpecializationTitleRes = R.string.notification_specialization_google_wallet_title,
                    ),
                    ActiveNotificationUiItem(
                        notification = CapturedNotification(
                            key = "0|com.example.wallet|2|null|10001",
                            packageName = "com.example.wallet",
                            title = "2 new alerts",
                            text = "Summary text",
                            body = "2 new alerts Summary text",
                            isGroupSummary = true,
                            postTimeMillis = 1_769_999_500_000L,
                        ),
                    ),
                ),
                isAccessGranted = true,
                snackbarHostState = remember { SnackbarHostState() },
                onNavigateBack = {},
                onOpenNotificationSettings = {},
                onCreateTemplate = {},
                onCopyBody = {},
                onCopyPackage = {},
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ActiveNotificationsNoAccessPreview() {
    FintozziTheme {
        Surface {
            ActiveNotificationsScreenContent(
                items = emptyList(),
                isAccessGranted = false,
                snackbarHostState = remember { SnackbarHostState() },
                onNavigateBack = {},
                onOpenNotificationSettings = {},
                onCreateTemplate = {},
                onCopyBody = {},
                onCopyPackage = {},
            )
        }
    }
}
