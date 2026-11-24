package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme

private val ProjectEditConfig = SimpleEntityEditConfig(
    editTitleRes = R.string.project_edit_title,
    newTitleRes = R.string.project_edit_new_title,
    saveActionRes = R.string.project_edit_save,
    nameLabelRes = R.string.project_edit_name_label,
    nameErrorRes = R.string.project_edit_name_error,
    activeLabelRes = R.string.project_edit_active_label,
    activeSummaryRes = R.string.project_edit_active_summary,
    capitalization = KeyboardCapitalization.Sentences,
)

@Composable
internal fun ProjectEditScreen(
    viewModel: ProjectEditViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SimpleEntityEditScreen(
        viewModel = viewModel,
        config = ProjectEditConfig,
        onNavigateBack = onNavigateBack,
        modifier = modifier,
    )
}

@Preview(showBackground = true)
@Composable
private fun ProjectEditNewPreview() {
    FintozziTheme {
        Surface {
            SimpleEntityEditScreenContent(
                uiState = SimpleEntityEditUiState(
                    isLoading = false,
                    isEditing = false,
                    title = "",
                    isActive = true,
                ),
                config = ProjectEditConfig,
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
private fun ProjectEditExistingPreview() {
    FintozziTheme {
        Surface {
            SimpleEntityEditScreenContent(
                uiState = SimpleEntityEditUiState(
                    isLoading = false,
                    isEditing = true,
                    title = "Home Renovation",
                    isActive = true,
                ),
                config = ProjectEditConfig,
                onNavigateBack = {},
                onSaveClick = {},
                onTitleChanged = {},
                onActiveChanged = {},
            )
        }
    }
}
