package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.ui.common.LabeledSwitchRow
import dev.jmakovicka.fintozzi.ui.common.TAG_COLOR_PALETTE
import dev.jmakovicka.fintozzi.ui.common.TagColorPicker
import dev.jmakovicka.fintozzi.ui.theme.FintozziTheme

@Composable
internal fun TagEditScreen(
    viewModel: TagEditViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(uiState.isSaved) {
        if (uiState.isSaved) {
            onNavigateBack()
        }
    }

    TagEditScreenContent(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onSaveClick = viewModel::save,
        onTitleChanged = viewModel::onTitleChanged,
        onColorChanged = viewModel::onColorChanged,
        onActiveChanged = viewModel::onActiveChanged,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TagEditScreenContent(
    uiState: TagEditUiState,
    onNavigateBack: () -> Unit,
    onSaveClick: () -> Unit,
    onTitleChanged: (String) -> Unit,
    onColorChanged: (Int?) -> Unit,
    onActiveChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.action_close),
                    )
                }
            },
            title = {
                Text(
                    text = stringResource(
                        if (uiState.isEditing) R.string.tag_edit_title else R.string.tag_edit_new_title,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            actions = {
                TextButton(
                    onClick = onSaveClick,
                    enabled = !uiState.isLoading && !uiState.isSaving,
                ) {
                    Text(text = stringResource(R.string.tag_edit_save))
                }
            },
            windowInsets = WindowInsets(0),
        )

        HorizontalDivider(
            thickness = Dp.Hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                OutlinedTextField(
                    value = uiState.title,
                    onValueChange = onTitleChanged,
                    label = { Text(stringResource(R.string.tag_edit_name_label)) },
                    isError = uiState.showTitleError,
                    supportingText = if (uiState.showTitleError) {
                        { Text(stringResource(R.string.tag_edit_name_error)) }
                    } else {
                        null
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { onSaveClick() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                )

                TagColorPicker(
                    selectedColor = uiState.color,
                    onColorSelected = onColorChanged,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )

                LabeledSwitchRow(
                    title = stringResource(R.string.tag_edit_active_label),
                    summary = stringResource(R.string.tag_edit_active_summary),
                    checked = uiState.isActive,
                    onCheckedChange = onActiveChanged,
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun TagEditNewPreview() {
    FintozziTheme {
        Surface {
            TagEditScreenContent(
                uiState = TagEditUiState(
                    isLoading = false,
                    isEditing = false,
                    title = "",
                    color = null,
                    isActive = true,
                ),
                onNavigateBack = {},
                onSaveClick = {},
                onTitleChanged = {},
                onColorChanged = {},
                onActiveChanged = {},
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun TagEditExistingPreview() {
    FintozziTheme {
        Surface {
            TagEditScreenContent(
                uiState = TagEditUiState(
                    isLoading = false,
                    isEditing = true,
                    title = "Home Renovation",
                    color = TAG_COLOR_PALETTE[5],
                    isActive = true,
                ),
                onNavigateBack = {},
                onSaveClick = {},
                onTitleChanged = {},
                onColorChanged = {},
                onActiveChanged = {},
            )
        }
    }
}
