package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.db.entities.PayeeId
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme

private val PayeeEditConfig = SimpleEntityEditConfig(
    editTitleRes = R.string.payee_edit_title,
    newTitleRes = R.string.payee_edit_new_title,
    saveActionRes = R.string.payee_edit_save,
    nameLabelRes = R.string.payee_edit_name_label,
    nameErrorRes = R.string.payee_edit_name_error,
    activeLabelRes = R.string.payee_edit_active_label,
    activeSummaryRes = R.string.payee_edit_active_summary,
    capitalization = KeyboardCapitalization.Words,
    aliasesLabelRes = R.string.payee_edit_aliases_label,
    aliasesPlaceholderRes = R.string.payee_edit_aliases_placeholder,
    aliasesSupportingRes = R.string.payee_edit_aliases_supporting,
)

@Composable
internal fun PayeeEditScreen(
    viewModel: PayeeEditViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    onSaved: ((PayeeId) -> Unit)? = null,
) {
    SimpleEntityEditScreen(
        viewModel = viewModel,
        config = PayeeEditConfig,
        onNavigateBack = onNavigateBack,
        onSaved = onSaved?.let { callback -> { id -> callback(PayeeId(id)) } },
        modifier = modifier,
    )
}

@Preview(showBackground = true)
@Composable
private fun PayeeEditNewPreview() {
    FintozziTheme {
        Surface {
            SimpleEntityEditScreenContent(
                uiState = SimpleEntityEditUiState(
                    isLoading = false,
                    isEditing = false,
                    title = "",
                    isActive = true,
                ),
                config = PayeeEditConfig,
                onNavigateBack = {},
                onSaveClick = {},
                onTitleChanged = {},
                onActiveChanged = {},
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PayeeEditExistingPreview() {
    FintozziTheme {
        Surface {
            SimpleEntityEditScreenContent(
                uiState = SimpleEntityEditUiState(
                    isLoading = false,
                    isEditing = true,
                    title = "Supermarket",
                    aliases = "SUPERMARKET #12\nSUPERMARKET ONLINE",
                    isActive = false,
                ),
                config = PayeeEditConfig,
                onNavigateBack = {},
                onSaveClick = {},
                onTitleChanged = {},
                onActiveChanged = {},
            )
        }
    }
}
