package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.annotation.StringRes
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.jmakovicka.fintozzi.R
import dev.jmakovicka.fintozzi.ui.common.LabeledSwitchRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
internal data class SimpleEntityEditUiState(
    val isLoading: Boolean = true,
    val isEditing: Boolean = false,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val savedEntityId: Long? = null,
    val title: String = "",
    val aliases: String = "",
    val isActive: Boolean = true,
    val showTitleError: Boolean = false,
)

internal data class SimpleEntityEditInitialData(
    val title: String,
    val isActive: Boolean,
    val aliases: String = "",
)

@Immutable
internal data class SimpleEntityEditConfig(
    @param:StringRes val editTitleRes: Int,
    @param:StringRes val newTitleRes: Int,
    @param:StringRes val saveActionRes: Int,
    @param:StringRes val nameLabelRes: Int,
    @param:StringRes val nameErrorRes: Int,
    @param:StringRes val activeLabelRes: Int,
    @param:StringRes val activeSummaryRes: Int,
    val capitalization: KeyboardCapitalization,
    @param:StringRes val aliasesLabelRes: Int? = null,
    @param:StringRes val aliasesPlaceholderRes: Int? = null,
    @param:StringRes val aliasesSupportingRes: Int? = null,
)

internal abstract class BaseSimpleEntityEditViewModel(
    private val entityId: Long?,
    private val maxTitleLength: Int,
    private val loadEntity: suspend (Long) -> SimpleEntityEditInitialData?,
    private val createEntity: suspend (title: String, isActive: Boolean, aliases: String?) -> Long,
    private val updateEntity: suspend (id: Long, title: String, isActive: Boolean, aliases: String?) -> Unit,
    private val initialTitle: String? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SimpleEntityEditUiState(isEditing = entityId != null))
    val uiState: StateFlow<SimpleEntityEditUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val prefilledTitle = initialTitle?.trim().orEmpty().take(maxTitleLength)
            if (entityId != null) {
                val existing = loadEntity(entityId)
                if (existing != null) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isEditing = true,
                            title = existing.title,
                            aliases = existing.aliases,
                            isActive = existing.isActive,
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isEditing = false,
                            title = prefilledTitle,
                        )
                    }
                }
            } else {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isEditing = false,
                        title = prefilledTitle,
                    )
                }
            }
        }
    }

    fun onTitleChanged(value: String) {
        val limited = value.take(maxTitleLength)
        _uiState.update { it.copy(title = limited, showTitleError = false) }
    }

    fun onAliasesChanged(value: String) {
        _uiState.update { it.copy(aliases = value) }
    }

    fun onActiveChanged(active: Boolean) {
        _uiState.update { it.copy(isActive = active) }
    }

    fun save() {
        val current = _uiState.value
        if (current.isSaving || current.isLoading) return

        val trimmedTitle = current.title.trim()
        if (trimmedTitle.isEmpty()) {
            _uiState.update { it.copy(showTitleError = true) }
            return
        }

        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            try {
                val aliasesArg = current.aliases.takeIf(String::isNotBlank)
                val savedId = if (entityId != null && current.isEditing) {
                    updateEntity(entityId, trimmedTitle, current.isActive, aliasesArg)
                    entityId
                } else {
                    createEntity(trimmedTitle, current.isActive, aliasesArg)
                }
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        isSaved = true,
                        savedEntityId = savedId,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                _uiState.update { it.copy(isSaving = false) }
            }
        }
    }
}

@Composable
internal fun SimpleEntityEditScreen(
    viewModel: BaseSimpleEntityEditViewModel,
    config: SimpleEntityEditConfig,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    onSaved: ((Long) -> Unit)? = null,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(uiState.isSaved, uiState.savedEntityId) {
        if (uiState.isSaved) {
            val savedId = uiState.savedEntityId
            if (savedId != null && onSaved != null) {
                onSaved(savedId)
            } else {
                onNavigateBack()
            }
        }
    }

    SimpleEntityEditScreenContent(
        uiState = uiState,
        config = config,
        onNavigateBack = onNavigateBack,
        onSaveClick = viewModel::save,
        onTitleChanged = viewModel::onTitleChanged,
        onAliasesChanged = viewModel::onAliasesChanged,
        onActiveChanged = viewModel::onActiveChanged,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SimpleEntityEditScreenContent(
    uiState: SimpleEntityEditUiState,
    config: SimpleEntityEditConfig,
    onNavigateBack: () -> Unit,
    onSaveClick: () -> Unit,
    onTitleChanged: (String) -> Unit,
    onActiveChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onAliasesChanged: (String) -> Unit = {},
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
                        if (uiState.isEditing) config.editTitleRes else config.newTitleRes,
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
                    Text(text = stringResource(config.saveActionRes))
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
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = uiState.title,
                    onValueChange = onTitleChanged,
                    label = { Text(stringResource(config.nameLabelRes)) },
                    isError = uiState.showTitleError,
                    supportingText = if (uiState.showTitleError) {
                        { Text(stringResource(config.nameErrorRes)) }
                    } else {
                        null
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = config.capitalization,
                        imeAction = if (config.aliasesLabelRes != null) ImeAction.Next else ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { onSaveClick() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                )

                val aliasesLabelRes = config.aliasesLabelRes
                if (aliasesLabelRes != null) {
                    OutlinedTextField(
                        value = uiState.aliases,
                        onValueChange = onAliasesChanged,
                        label = { Text(stringResource(aliasesLabelRes)) },
                        placeholder = config.aliasesPlaceholderRes?.let { res ->
                            { Text(stringResource(res)) }
                        },
                        supportingText = config.aliasesSupportingRes?.let { res ->
                            { Text(stringResource(res)) }
                        },
                        minLines = 3,
                        maxLines = 8,
                        keyboardOptions = KeyboardOptions(
                            capitalization = config.capitalization,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                    )
                }

                LabeledSwitchRow(
                    title = stringResource(config.activeLabelRes),
                    summary = stringResource(config.activeSummaryRes),
                    checked = uiState.isActive,
                    onCheckedChange = onActiveChanged,
                )
            }
        }
    }
}
