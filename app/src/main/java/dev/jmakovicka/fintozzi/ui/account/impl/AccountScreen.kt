package dev.jmakovicka.fintozzi.ui.account.impl

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Contactless
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.RequestQuote
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.account.AccountReorder
import dev.jmakovicka.fintozzi.db.entities.AccountId
import dev.jmakovicka.fintozzi.db.entities.AccountType
import dev.jmakovicka.fintozzi.data.setup.SetupBootstrapSnapshot
import dev.jmakovicka.fintozzi.data.setup.SetupRequirement
import dev.jmakovicka.fintozzi.ui.common.AmountSign
import dev.jmakovicka.fintozzi.ui.common.amountColor
import dev.jmakovicka.fintozzi.ui.common.FloatingBottomBar
import dev.jmakovicka.fintozzi.ui.common.SetupBootstrapGuide
import dev.jmakovicka.fintozzi.ui.common.SetupBootstrapViewModel
import dev.jmakovicka.fintozzi.ui.common.TopBarTotalPill
import dev.jmakovicka.fintozzi.ui.common.rememberScrollAwareVisibilityState
import dev.jmakovicka.fintozzi.ui.common.rememberSetupRestoreLauncher
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme
import dev.jmakovicka.fintozzi.ui.theme.LocalFintozziColors
import dev.jmakovicka.fintozzi.ui.theme.increaseFontSize
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.time.Instant

@Composable
internal fun AccountScreen(
    onAccountClick: (AccountId, String) -> Unit,
    onCreateAccountClick: () -> Unit,
    onEditAccountClick: (AccountId) -> Unit,
    onNewTransactionClick: (AccountId) -> Unit,
    onNewTransferClick: (AccountId) -> Unit,
    onUpdateBalanceClick: (AccountId) -> Unit,
    onTotalClick: () -> Unit,
    onSetupCurrencies: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AccountViewModel = hiltViewModel(),
    setupViewModel: SetupBootstrapViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val setupUiState by setupViewModel.uiState.collectAsStateWithLifecycle()
    val onRestoreBackup = rememberSetupRestoreLauncher(setupViewModel)

    AccountScreenContent(
        uiState = uiState,
        onAccountClick = onAccountClick,
        onCreateAccountClick = onCreateAccountClick,
        onEditAccountClick = onEditAccountClick,
        onNewTransactionClick = onNewTransactionClick,
        onNewTransferClick = onNewTransferClick,
        onUpdateBalanceClick = onUpdateBalanceClick,
        onSetAccountActiveClick = viewModel::setAccountActive,
        onDeleteAccountClick = viewModel::deleteAccount,
        onReorderAccounts = viewModel::reorderAccounts,
        onTotalClick = onTotalClick,
        setupSnapshot = setupUiState.snapshot,
        isSetupLoading = setupUiState.isLoading,
        onSetupCurrencies = onSetupCurrencies,
        onRestoreBackup = onRestoreBackup,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AccountScreenContent(
    uiState: AccountListUiState,
    onAccountClick: (AccountId, String) -> Unit,
    onCreateAccountClick: () -> Unit,
    onEditAccountClick: (AccountId) -> Unit,
    onNewTransactionClick: (AccountId) -> Unit,
    onNewTransferClick: (AccountId) -> Unit,
    onTotalClick: () -> Unit,
    modifier: Modifier = Modifier,
    onUpdateBalanceClick: (AccountId) -> Unit = {},
    onSetAccountActiveClick: (AccountId, Boolean) -> Unit = { _, _ -> },
    onDeleteAccountClick: (AccountId) -> Unit = {},
    onReorderAccounts: (List<AccountId>) -> Unit = {},
    initialReorderMode: Boolean = false,
    setupSnapshot: SetupBootstrapSnapshot = SetupBootstrapSnapshot.ALL_READY,
    isSetupLoading: Boolean = false,
    onSetupCurrencies: () -> Unit = {},
    onRestoreBackup: () -> Unit = {},
) {
    val locale = LocalLocale.current.platformLocale
    val dateFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT)
            .withLocale(locale)
            .withZone(ZoneId.systemDefault())
    }
    val listState = rememberLazyListState()
    val scrollVisibility = rememberScrollAwareVisibilityState(listState = listState)
    val isScrolled by remember(listState) {
        derivedStateOf { listState.canScrollBackward }
    }
    var actionsAccount by remember { mutableStateOf<AccountListItemUiModel?>(null) }
    var pendingCloseAccount by remember { mutableStateOf<AccountListItemUiModel?>(null) }
    var pendingDeleteAccount by remember { mutableStateOf<AccountListItemUiModel?>(null) }

    val canReorder = remember(uiState.accounts) {
        AccountReorder.canReorder(uiState.accounts.map { it.isActive })
    }
    var isReorderMode by remember { mutableStateOf(initialReorderMode && canReorder) }
    var localAccounts by remember { mutableStateOf(uiState.accounts) }
    var orderBeforeDrag by remember { mutableStateOf<List<AccountId>>(emptyList()) }
    var pendingReorderedIds by remember { mutableStateOf<List<AccountId>?>(null) }

    val dragState = rememberAccountReorderDragState(
        lazyListState = listState,
        groupBounds = { index -> accountGroupBounds(localAccounts, index) },
        onDragStart = { orderBeforeDrag = localAccounts.map { it.id } },
        onMove = { fromIndex, toIndex ->
            localAccounts = AccountReorder.moveWithinGroup(
                items = localAccounts,
                fromIndex = fromIndex,
                toIndex = toIndex,
                groupOf = { it.isActive },
            )
        },
        onDragEnd = {
            val currentIds = localAccounts.map { it.id }
            if (AccountReorder.hasOrderChanged(orderBeforeDrag, currentIds)) {
                pendingReorderedIds = currentIds
                onReorderAccounts(currentIds)
            }
        },
    )

    LaunchedEffect(canReorder) {
        if (!canReorder && isReorderMode) {
            isReorderMode = false
        }
    }

    LaunchedEffect(uiState.accounts, dragState.isDragging, isReorderMode) {
        if (!isReorderMode) {
            pendingReorderedIds = null
            localAccounts = uiState.accounts
            return@LaunchedEffect
        }
        if (dragState.isDragging) return@LaunchedEffect

        val expectedIds = pendingReorderedIds
        val incomingIds = uiState.accounts.map { it.id }
        val incomingById = uiState.accounts.associateBy { it.id }
        if (expectedIds == null) {
            localAccounts = uiState.accounts
        } else if (incomingIds == expectedIds || incomingById.keys != expectedIds.toSet()) {
            pendingReorderedIds = null
            localAccounts = uiState.accounts
        } else {
            // Preserve the optimistic order until Room emits the persisted order, while still
            // reflecting live field updates on individual accounts.
            localAccounts = expectedIds.mapNotNull { incomingById[it] }
        }
    }

    BackHandler(enabled = isReorderMode) {
        isReorderMode = false
    }

    val displayedAccounts = if (isReorderMode) localAccounts else uiState.accounts
    val moveUpLabel = stringResource(R.string.account_reorder_move_up)
    val moveDownLabel = stringResource(R.string.account_reorder_move_down)

    Column(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollVisibility.nestedScrollConnection),
    ) {
        TopAppBar(
            title = {
                Text(
                    text = stringResource(
                        if (isReorderMode) R.string.account_reorder_title else R.string.nav_accounts,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            actions = {
                if (isReorderMode) {
                    TextButton(
                        onClick = { isReorderMode = false },
                        modifier = Modifier.padding(end = 4.dp),
                    ) {
                        Text(text = stringResource(R.string.account_reorder_done))
                    }
                } else {
                    if (canReorder) {
                        IconButton(onClick = {
                            pendingReorderedIds = null
                            localAccounts = uiState.accounts
                            isReorderMode = true
                        }) {
                            Icon(
                                imageVector = Icons.Default.SwapVert,
                                contentDescription = stringResource(R.string.account_reorder),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (uiState.total != null) {
                        val (valueText, valueColor) = when (val total = uiState.total) {
                            is AccountsTotalUiModel.Value -> total.formattedAmount to amountColor(total.sign)
                            is AccountsTotalUiModel.MissingRate -> {
                                stringResource(R.string.account_total_not_available) to MaterialTheme.colorScheme.error
                            }
                        }
                        TopBarTotalPill(
                            valueText = valueText,
                            valueColor = valueColor,
                            contentDescription = stringResource(R.string.account_total_content_description),
                            onClick = onTotalClick,
                            modifier = Modifier.padding(start = 4.dp, end = 12.dp),
                        )
                    }
                }
            },
            windowInsets = WindowInsets(0),
        )

        if (isScrolled) {
            HorizontalDivider(
                thickness = Dp.Hairline,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
        }

        val needsCurrencySetup = !uiState.isLoading &&
            !isSetupLoading &&
            uiState.accounts.isEmpty() &&
            !setupSnapshot.isSatisfied(SetupRequirement.CURRENCIES)

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            when {
                needsCurrencySetup -> {
                    SetupBootstrapGuide(
                        requirement = SetupRequirement.CURRENCIES,
                        snapshot = setupSnapshot,
                        onSetupCurrencies = onSetupCurrencies,
                        onRestoreBackup = onRestoreBackup,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                !uiState.isLoading && !isSetupLoading && uiState.accounts.isEmpty() -> {
                    EmptyAccountsState(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 32.dp)
                            .padding(bottom = 88.dp),
                    )
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = if (isReorderMode) 24.dp else 96.dp),
                    ) {
                        itemsIndexed(
                            items = displayedAccounts,
                            key = { _, item -> item.id.value },
                        ) { index, item ->
                            val isDragged = isReorderMode && dragState.isDraggingItem(item.id.value)
                            val groupRange = if (isReorderMode) {
                                accountGroupBounds(displayedAccounts, index)
                            } else {
                                IntRange.EMPTY
                            }
                            val canDragItem = isReorderMode && groupRange.first < groupRange.last
                            val canMoveUp = canDragItem && index > groupRange.first
                            val canMoveDown = canDragItem && index < groupRange.last

                            val itemModifier = if (isDragged) {
                                Modifier
                                    .zIndex(1f)
                                    .graphicsLayer { translationY = dragState.draggingItemOffset }
                            } else {
                                Modifier.animateItem()
                            }

                            val accessibilityModifier = if (canDragItem) {
                                Modifier.semantics {
                                    customActions = buildList {
                                        if (canMoveUp) {
                                            add(
                                                CustomAccessibilityAction(moveUpLabel) {
                                                    val updated = AccountReorder.moveWithinGroup(
                                                        items = localAccounts,
                                                        fromIndex = index,
                                                        toIndex = index - 1,
                                                        groupOf = { it.isActive },
                                                    )
                                                    val updatedIds = updated.map { it.id }
                                                    localAccounts = updated
                                                    pendingReorderedIds = updatedIds
                                                    onReorderAccounts(updatedIds)
                                                    true
                                                },
                                            )
                                        }
                                        if (canMoveDown) {
                                            add(
                                                CustomAccessibilityAction(moveDownLabel) {
                                                    val updated = AccountReorder.moveWithinGroup(
                                                        items = localAccounts,
                                                        fromIndex = index,
                                                        toIndex = index + 1,
                                                        groupOf = { it.isActive },
                                                    )
                                                    val updatedIds = updated.map { it.id }
                                                    localAccounts = updated
                                                    pendingReorderedIds = updatedIds
                                                    onReorderAccounts(updatedIds)
                                                    true
                                                },
                                            )
                                        }
                                    }
                                }
                            } else {
                                Modifier
                            }

                            Column(modifier = itemModifier.then(accessibilityModifier)) {
                                Surface(
                                    color = if (isDragged) {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    } else {
                                        Color.Transparent
                                    },
                                    shadowElevation = if (isDragged) 6.dp else 0.dp,
                                ) {
                                    AccountListRow(
                                        item = item,
                                        formattedDate = formatAccountDate(item.displayDate, dateFormatter),
                                        onClick = { onAccountClick(item.id, item.title) },
                                        onActionsClick = { actionsAccount = item },
                                        isReorderMode = isReorderMode,
                                        canDrag = canDragItem,
                                        isDragging = isDragged,
                                        dragHandleModifier = if (canDragItem) {
                                            Modifier.reorderDragHandle(
                                                key = item.id.value,
                                                dragState = dragState,
                                            )
                                        } else {
                                            Modifier
                                        },
                                    )
                                }
                                if (index < displayedAccounts.lastIndex && !isDragged) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 68.dp, end = 16.dp),
                                        thickness = Dp.Hairline,
                                        color = MaterialTheme.colorScheme.outlineVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (!needsCurrencySetup && !isReorderMode) {
                FloatingBottomBar(
                    visible = scrollVisibility.isVisible,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    trailingContent = {
                        FloatingActionButton(
                            onClick = onCreateAccountClick,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = stringResource(R.string.account_create),
                            )
                        }
                    },
                )
            }
        }
    }

    actionsAccount?.let { selectedAccount ->
        AccountActionsBottomSheet(
            account = selectedAccount,
            onDismiss = { actionsAccount = null },
            onActionClick = { action ->
                actionsAccount = null
                when (action) {
                    AccountQuickAction.EDIT -> onEditAccountClick(selectedAccount.id)
                    AccountQuickAction.NEW_TRANSACTION -> onNewTransactionClick(selectedAccount.id)
                    AccountQuickAction.NEW_TRANSFER -> onNewTransferClick(selectedAccount.id)
                    AccountQuickAction.UPDATE_BALANCE -> onUpdateBalanceClick(selectedAccount.id)
                    AccountQuickAction.TOGGLE_ACTIVE -> {
                        if (selectedAccount.isActive) {
                            pendingCloseAccount = selectedAccount
                        } else {
                            onSetAccountActiveClick(selectedAccount.id, true)
                        }
                    }
                    AccountQuickAction.DELETE -> pendingDeleteAccount = selectedAccount
                }
            },
        )
    }

    pendingCloseAccount?.let { accountToClose ->
        AlertDialog(
            onDismissRequest = { pendingCloseAccount = null },
            icon = {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                )
            },
            title = {
                Text(text = stringResource(R.string.account_close_confirm_title))
            },
            text = {
                Text(
                    text = stringResource(
                        R.string.account_close_confirm_message,
                        accountToClose.title,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingCloseAccount = null
                        onSetAccountActiveClick(accountToClose.id, false)
                    },
                ) {
                    Text(text = stringResource(R.string.action_close))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingCloseAccount = null }) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            },
        )
    }

    pendingDeleteAccount?.let { accountToDelete ->
        AlertDialog(
            onDismissRequest = { pendingDeleteAccount = null },
            icon = {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = {
                Text(text = stringResource(R.string.account_delete_confirm_title))
            },
            text = {
                Text(
                    text = stringResource(
                        R.string.account_delete_confirm_message,
                        accountToDelete.title,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteAccount = null
                        onDeleteAccountClick(accountToDelete.id)
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text(text = stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteAccount = null }) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

private fun accountGroupBounds(
    accounts: List<AccountListItemUiModel>,
    index: Int,
): IntRange {
    if (index !in accounts.indices) return IntRange.EMPTY
    val targetActive = accounts[index].isActive
    var start = index
    while (start > 0 && accounts[start - 1].isActive == targetActive) {
        start--
    }
    var end = index
    while (end < accounts.lastIndex && accounts[end + 1].isActive == targetActive) {
        end++
    }
    return start..end
}

@Composable
private fun AccountListRow(
    item: AccountListItemUiModel,
    formattedDate: String,
    onClick: () -> Unit,
    onActionsClick: () -> Unit,
    modifier: Modifier = Modifier,
    isReorderMode: Boolean = false,
    canDrag: Boolean = false,
    isDragging: Boolean = false,
    dragHandleModifier: Modifier = Modifier,
) {
    val titleColor = if (item.isActive) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val subtitle = buildAccountSubtitle(
        issuer = item.issuer,
        number = item.number,
        fallbackTypeLabel = stringResource(item.type.labelRes()),
        closedSuffix = if (item.isActive) null else stringResource(R.string.account_closed_label),
    )

    val rowClickModifier = if (isReorderMode) {
        Modifier
    } else {
        Modifier.combinedClickable(
            onClick = onClick,
            onLongClick = onActionsClick,
            onLongClickLabel = stringResource(R.string.account_more_actions),
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(rowClickModifier)
            .padding(
                start = 12.dp,
                end = if (isReorderMode) 16.dp else 4.dp,
                top = 4.dp,
                bottom = 4.dp,
            ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isReorderMode) {
                AccountDragHandle(
                    accountTitle = item.title,
                    enabled = canDrag,
                    isDragging = isDragging,
                    modifier = dragHandleModifier,
                )
            } else {
                AccountTypeIconBadge(
                    type = item.type,
                    isActive = item.isActive,
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp, end = 8.dp),
            ) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall.increaseFontSize(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall.increaseFontSize(),
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = formattedDate,
                    style = MaterialTheme.typography.bodySmall.increaseFontSize(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            val isAmountMuted = !item.isIncludeIntoTotals || !item.isActive
            Column(
                horizontalAlignment = Alignment.End,
            ) {
                Text(
                    text = item.formattedPrimaryAmount,
                    style = MaterialTheme.typography.titleSmall.increaseFontSize().copy(
                        fontWeight = if (isAmountMuted) FontWeight.Medium else FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = amountColor(item.primaryAmountSign, muted = isAmountMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    softWrap = false,
                )
                if (item.formattedSecondaryAmount != null && item.secondaryAmountSign != null) {
                    Text(
                        text = item.formattedSecondaryAmount,
                        style = MaterialTheme.typography.bodySmall.increaseFontSize().copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = amountColor(item.secondaryAmountSign, muted = isAmountMuted),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        softWrap = false,
                    )
                }
            }

            if (!isReorderMode) {
                IconButton(
                    onClick = onActionsClick,
                    modifier = Modifier.padding(start = 2.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.account_more_actions),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (item.creditLimitProgress != null) {
            Spacer(modifier = Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { item.creditLimitProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 52.dp, end = 12.dp)
                    .height(3.dp)
                    .clip(CircleShape),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                strokeCap = StrokeCap.Round,
                drawStopIndicator = {},
            )
        }
    }
}

@Composable
private fun AccountDragHandle(
    accountTitle: String,
    enabled: Boolean,
    isDragging: Boolean,
    modifier: Modifier = Modifier,
) {
    val handleDescription = stringResource(R.string.account_reorder_drag_handle, accountTitle)
    val tint = when {
        isDragging -> MaterialTheme.colorScheme.primary
        enabled -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    }

    Box(
        modifier = modifier
            .size(40.dp)
            .semantics { contentDescription = handleDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Default.DragHandle,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
internal fun AccountTypeIconBadge(
    type: AccountType,
    isActive: Boolean,
    modifier: Modifier = Modifier,
) {
    val containerColor = if (isActive) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val iconColor = if (isActive) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(modifier = modifier.size(40.dp)) {
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(containerColor)
                .alpha(if (isActive) 1f else 0.65f),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = type.icon(),
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(20.dp),
            )
        }

        if (!isActive) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.surface,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(10.dp),
                )
            }
        }
    }
}

@Composable
private fun EmptyAccountsState(
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Default.AccountBalanceWallet,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(32.dp),
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.account_empty_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.account_empty_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

internal fun buildAccountSubtitle(
    issuer: String?,
    number: String?,
    fallbackTypeLabel: String,
    closedSuffix: String? = null,
): String {
    val base = buildString {
        val trimmedIssuer = issuer?.trim().orEmpty()
        val trimmedNumber = number?.trim().orEmpty()
        if (trimmedIssuer.isNotEmpty()) {
            append(trimmedIssuer)
        }
        if (trimmedNumber.isNotEmpty()) {
            if (isNotEmpty()) append(' ')
            append('#').append(trimmedNumber)
        }
        if (isEmpty()) {
            append(fallbackTypeLabel)
        }
    }
    return if (closedSuffix != null) "$base · $closedSuffix" else base
}

private fun formatAccountDate(instant: Instant, formatter: DateTimeFormatter): String {
    val javaInstant = java.time.Instant.ofEpochMilli(instant.toEpochMilliseconds())
    return formatter.format(javaInstant)
}

internal fun AccountType.icon(): ImageVector = when (this) {
    AccountType.CASH -> Icons.Default.Payments
    AccountType.BANK -> Icons.Default.AccountBalance
    AccountType.DEBIT_CARD -> Icons.Default.CreditCard
    AccountType.CREDIT_CARD -> Icons.Default.CreditCard
    AccountType.ELECTRONIC -> Icons.Default.Contactless
    AccountType.ASSET -> Icons.Default.Savings
    AccountType.LIABILITY -> Icons.Default.RequestQuote
    AccountType.OTHER -> Icons.Default.AccountBalanceWallet
}

@StringRes
internal fun AccountType.labelRes(): Int = when (this) {
    AccountType.CASH -> R.string.account_type_cash
    AccountType.BANK -> R.string.account_type_bank
    AccountType.DEBIT_CARD -> R.string.account_type_debit_card
    AccountType.CREDIT_CARD -> R.string.account_type_credit_card
    AccountType.ELECTRONIC -> R.string.account_type_electronic
    AccountType.ASSET -> R.string.account_type_asset
    AccountType.LIABILITY -> R.string.account_type_liability
    AccountType.OTHER -> R.string.account_type_other
}

internal val previewAccountsState = AccountListUiState(
    isLoading = false,
    accounts = listOf(
        AccountListItemUiModel(
            id = AccountId(1),
            title = "Wallet",
            type = AccountType.CASH,
            issuer = null,
            number = null,
            isActive = true,
            isIncludeIntoTotals = true,
            displayDate = Instant.fromEpochMilliseconds(1763683200000L),
            formattedPrimaryAmount = "245.50 €",
            primaryAmountSign = AmountSign.POSITIVE,
            currencyName = "Euro",
        ),
        AccountListItemUiModel(
            id = AccountId(2),
            title = "Main Checking",
            type = AccountType.BANK,
            issuer = "Demo Bank",
            number = "4821",
            isActive = true,
            isIncludeIntoTotals = true,
            displayDate = Instant.fromEpochMilliseconds(1763596800000L),
            formattedPrimaryAmount = "4,820.00 €",
            primaryAmountSign = AmountSign.POSITIVE,
            currencyName = "Euro",
            note = "Primary household account",
        ),
        AccountListItemUiModel(
            id = AccountId(3),
            title = "Travel Credit Card",
            type = AccountType.CREDIT_CARD,
            issuer = "Demo Bank",
            number = "9012",
            isActive = true,
            isIncludeIntoTotals = true,
            displayDate = Instant.fromEpochMilliseconds(1763510400000L),
            formattedPrimaryAmount = "1,650.00 €",
            primaryAmountSign = AmountSign.POSITIVE,
            formattedSecondaryAmount = "-350.00 €",
            secondaryAmountSign = AmountSign.NEGATIVE,
            creditLimitProgress = 0.825f,
            currencyName = "Euro",
        ),
        AccountListItemUiModel(
            id = AccountId(4),
            title = "Emergency Reserve",
            type = AccountType.ASSET,
            issuer = "Demo Bank",
            number = null,
            isActive = true,
            isIncludeIntoTotals = false,
            displayDate = Instant.fromEpochMilliseconds(1763424000000L),
            formattedPrimaryAmount = "2,500.00 €",
            primaryAmountSign = AmountSign.POSITIVE,
            currencyName = "Euro",
        ),
        AccountListItemUiModel(
            id = AccountId(5),
            title = "Online Wallet",
            type = AccountType.ELECTRONIC,
            issuer = "PayPal",
            number = null,
            isActive = true,
            isIncludeIntoTotals = true,
            displayDate = Instant.fromEpochMilliseconds(1763424000000L),
            formattedPrimaryAmount = "$0.00",
            primaryAmountSign = AmountSign.ZERO,
            currencyName = "US Dollar",
        ),
        AccountListItemUiModel(
            id = AccountId(6),
            title = "Old Savings Account",
            type = AccountType.ASSET,
            issuer = "Archive Bank",
            number = null,
            isActive = false,
            isIncludeIntoTotals = false,
            displayDate = Instant.fromEpochMilliseconds(1700000000000L),
            formattedPrimaryAmount = "0.00 €",
            primaryAmountSign = AmountSign.ZERO,
            currencyName = "Euro",
        ),
    ),
    total = AccountsTotalUiModel.Value(
        formattedAmount = "4,715.50 €",
        sign = AmountSign.POSITIVE,
    ),
)

@Preview(name = "Account List Light", showBackground = true)
@Composable
private fun AccountScreenLightPreview() {
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            AccountScreenContent(
                uiState = previewAccountsState,
                onAccountClick = { _, _ -> },
                onCreateAccountClick = {},
                onEditAccountClick = {},
                onNewTransactionClick = {},
                onNewTransferClick = {},
                onTotalClick = {},
            )
        }
    }
}

@Preview(name = "Account List Dark", showBackground = true)
@Composable
private fun AccountScreenDarkPreview() {
    FintozziTheme(darkTheme = true, dynamicColor = false) {
        Surface {
            AccountScreenContent(
                uiState = previewAccountsState,
                onAccountClick = { _, _ -> },
                onCreateAccountClick = {},
                onEditAccountClick = {},
                onNewTransactionClick = {},
                onNewTransferClick = {},
                onTotalClick = {},
            )
        }
    }
}

@Preview(name = "Account List Reorder", showBackground = true)
@Composable
private fun AccountScreenReorderPreview() {
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            AccountScreenContent(
                uiState = previewAccountsState,
                onAccountClick = { _, _ -> },
                onCreateAccountClick = {},
                onEditAccountClick = {},
                onNewTransactionClick = {},
                onNewTransferClick = {},
                onTotalClick = {},
                initialReorderMode = true,
            )
        }
    }
}

@Preview(name = "Account List Empty", showBackground = true)
@Composable
private fun AccountScreenEmptyPreview() {
    FintozziTheme(darkTheme = false, dynamicColor = false) {
        Surface {
            AccountScreenContent(
                uiState = AccountListUiState(isLoading = false),
                onAccountClick = { _, _ -> },
                onCreateAccountClick = {},
                onEditAccountClick = {},
                onNewTransactionClick = {},
                onNewTransferClick = {},
                onTotalClick = {},
            )
        }
    }
}
