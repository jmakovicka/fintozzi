package dev.jmakovicka.fintozzi.ui.common

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.data.setup.SetupBootstrapSnapshot
import dev.jmakovicka.fintozzi.data.setup.SetupRequirement
import dev.jmakovicka.fintozzi.data.setup.SetupStep
import dev.jmakovicka.fintozzi.data.setup.SetupStepStatus
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme

/**
 * Hosts the SAF backup-restore document picker, blocking progress dialog, and restore
 * result dialog backed by [viewModel], returning a callback that triggers database restore.
 */
@Composable
fun rememberSetupRestoreLauncher(
    viewModel: SetupBootstrapViewModel,
): () -> Unit {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val restoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.restoreDatabase(uri)
        }
    }

    if (uiState.isRestoring) {
        BlockingProgressDialog(message = stringResource(R.string.restore_database_in_progress))
    }

    when (val result = uiState.restoreResult) {
        is SetupRestoreResult.Success -> {
            AlertDialog(
                onDismissRequest = viewModel::dismissRestoreResult,
                title = { Text(stringResource(R.string.restore_success_title)) },
                text = {
                    Text(
                        stringResource(
                            R.string.restore_success_message,
                            result.summary.accountsCount,
                            result.summary.categoriesCount,
                            result.summary.transactionsCount,
                            result.summary.budgetsCount,
                        ),
                    )
                },
                confirmButton = {
                    TextButton(onClick = viewModel::dismissRestoreResult) {
                        Text(stringResource(R.string.action_ok))
                    }
                },
            )
        }
        is SetupRestoreResult.Error -> {
            AlertDialog(
                onDismissRequest = viewModel::dismissRestoreResult,
                title = { Text(stringResource(R.string.restore_error_title)) },
                text = {
                    Text(result.detail ?: stringResource(R.string.backup_restore_unknown_error))
                },
                confirmButton = {
                    TextButton(onClick = viewModel::dismissRestoreResult) {
                        Text(stringResource(R.string.action_ok))
                    }
                },
            )
        }
        null -> Unit
    }

    return {
        if (!uiState.isRestoring) {
            restoreLauncher.launch(arrayOf("*/*"))
        }
    }
}

/**
 * Reusable onboarding guide that walks the user through the required database setup path
 * (`Currencies` or `Restore from backup` -> `Accounts` -> optionally `Transactions`) before
 * regular empty-state help texts are shown.
 */
@Composable
fun SetupBootstrapGuide(
    requirement: SetupRequirement,
    snapshot: SetupBootstrapSnapshot,
    onSetupCurrencies: () -> Unit,
    onRestoreBackup: () -> Unit,
    onSetupAccounts: () -> Unit = {},
    onCreateTransaction: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val activeStep = snapshot.nextMissingStep(requirement) ?: return
    val steps = snapshot.stepsFor(requirement)

    val (icon, titleRes, subtitleRes) = when (activeStep) {
        SetupStep.CURRENCIES -> Triple(
            Icons.Default.Payments,
            R.string.setup_guide_currencies_title,
            R.string.setup_guide_currencies_subtitle,
        )
        SetupStep.ACCOUNTS -> Triple(
            Icons.Default.AccountBalanceWallet,
            R.string.setup_guide_accounts_title,
            R.string.setup_guide_accounts_subtitle,
        )
        SetupStep.TRANSACTIONS -> Triple(
            Icons.AutoMirrored.Filled.ReceiptLong,
            R.string.setup_guide_transactions_title,
            R.string.setup_guide_transactions_subtitle,
        )
    }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 360.dp),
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
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(32.dp),
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = stringResource(subtitleRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(20.dp))

            SetupStepChecklistCard(
                steps = steps,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(20.dp))

            when (activeStep) {
                SetupStep.CURRENCIES -> {
                    SetupPrimaryActionButton(
                        icon = Icons.Default.Payments,
                        labelRes = R.string.setup_guide_action_currencies,
                        onClick = onSetupCurrencies,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onRestoreBackup,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Restore,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = stringResource(R.string.setup_guide_action_restore))
                    }
                }
                SetupStep.ACCOUNTS -> {
                    SetupPrimaryActionButton(
                        icon = Icons.Default.AccountBalanceWallet,
                        labelRes = R.string.setup_guide_action_accounts,
                        onClick = onSetupAccounts,
                    )
                }
                SetupStep.TRANSACTIONS -> {
                    SetupPrimaryActionButton(
                        icon = Icons.Default.Add,
                        labelRes = R.string.setup_guide_action_transaction,
                        onClick = onCreateTransaction,
                    )
                }
            }
        }
    }
}

@Composable
private fun SetupPrimaryActionButton(
    icon: ImageVector,
    @StringRes labelRes: Int,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = stringResource(labelRes))
    }
}

@Composable
private fun SetupStepChecklistCard(
    steps: List<SetupStepStatus>,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            steps.forEachIndexed { index, status ->
                SetupStepRow(
                    stepNumber = index + 1,
                    status = status,
                )
            }
        }
    }
}

@Composable
private fun SetupStepRow(
    stepNumber: Int,
    status: SetupStepStatus,
) {
    val labelRes = when (status.step) {
        SetupStep.CURRENCIES -> R.string.setup_guide_step_currencies
        SetupStep.ACCOUNTS -> R.string.setup_guide_step_accounts
        SetupStep.TRANSACTIONS -> R.string.setup_guide_step_transactions
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when {
            status.isCompleted -> {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = stringResource(R.string.setup_guide_step_completed_cd),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
            }
            status.isCurrent -> {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stepNumber.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
            else -> {
                Surface(
                    modifier = Modifier.size(24.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = stepNumber.toString(),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (status.isCurrent) FontWeight.SemiBold else FontWeight.Normal,
            color = if (status.isCurrent) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

@Preview(name = "Setup Guide - Step 1 Currencies", showBackground = true)
@Composable
private fun SetupBootstrapGuideCurrenciesPreview() {
    FintozziTheme {
        Surface {
            SetupBootstrapGuide(
                requirement = SetupRequirement.ACCOUNTS,
                snapshot = SetupBootstrapSnapshot.EMPTY,
                onSetupCurrencies = {},
                onRestoreBackup = {},
                onSetupAccounts = {},
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Preview(name = "Setup Guide - Step 2 Accounts", showBackground = true)
@Composable
private fun SetupBootstrapGuideAccountsPreview() {
    FintozziTheme {
        Surface {
            SetupBootstrapGuide(
                requirement = SetupRequirement.ACCOUNTS,
                snapshot = SetupBootstrapSnapshot(
                    hasCurrencies = true,
                    hasAccounts = false,
                    hasTransactions = false,
                ),
                onSetupCurrencies = {},
                onRestoreBackup = {},
                onSetupAccounts = {},
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Preview(name = "Setup Guide - Step 3 Transactions (Reports)", showBackground = true)
@Composable
private fun SetupBootstrapGuideTransactionsPreview() {
    FintozziTheme {
        Surface {
            SetupBootstrapGuide(
                requirement = SetupRequirement.TRANSACTIONS,
                snapshot = SetupBootstrapSnapshot(
                    hasCurrencies = true,
                    hasAccounts = true,
                    hasTransactions = false,
                ),
                onSetupCurrencies = {},
                onRestoreBackup = {},
                onSetupAccounts = {},
                onCreateTransaction = {},
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
