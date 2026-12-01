package dev.jmakovicka.fintozzi.ui.entities.impl

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.attribute.AttributeEditableFields
import dev.jmakovicka.fintozzi.data.attribute.AttributeValueCodec
import dev.jmakovicka.fintozzi.data.repository.AttributeRepository
import dev.jmakovicka.fintozzi.db.entities.AttributeId
import dev.jmakovicka.fintozzi.db.entities.AttributeType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

@Immutable
internal data class AttributeListEntryItem(
    val id: Long,
    val value: String,
)

@Immutable
internal data class AttributeEditUiState(
    val isLoading: Boolean = true,
    val isEditing: Boolean = false,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val title: String = "",
    val type: AttributeType = AttributeType.TEXT,
    val listEntries: List<AttributeListEntryItem> = emptyList(),
    val defaultListEntryId: Long? = null,
    val checkboxCheckedLabel: String = "",
    val checkboxUncheckedLabel: String = "",
    val defaultValueText: String = "",
    val defaultValueChecked: Boolean = false,
    val showTitleError: Boolean = false,
    val showCheckboxLabelsError: Boolean = false,
)

@HiltViewModel(assistedFactory = AttributeEditViewModel.Factory::class)
internal class AttributeEditViewModel @AssistedInject constructor(
    @Assisted private val attributeId: Long?,
    private val attributeRepository: AttributeRepository,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(attributeId: Long?): AttributeEditViewModel
    }

    private val nextEntryId = AtomicLong(1L)

    private val _uiState = MutableStateFlow(AttributeEditUiState(isEditing = attributeId != null))
    val uiState: StateFlow<AttributeEditUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            if (attributeId != null) {
                val existing = attributeRepository.getAttribute(AttributeId(attributeId))
                if (existing != null) {
                    val (checkedLabel, uncheckedLabel) = if (existing.type == AttributeType.CHECKBOX) {
                        AttributeValueCodec.parseCheckboxLabels(existing.listValues)
                    } else {
                        "" to ""
                    }
                    val (listEntries, defaultListEntryId) = if (existing.type == AttributeType.LIST) {
                        buildInitialListEntries(
                            rawListValues = existing.listValues,
                            rawDefaultValue = existing.defaultValue,
                        )
                    } else {
                        listOf(newListEntry()) to null
                    }
                    val defaultChecked = if (existing.type == AttributeType.CHECKBOX) {
                        AttributeValueCodec.parseCheckboxDefault(existing.defaultValue)
                    } else {
                        false
                    }
                    val defaultText = if (
                        existing.type == AttributeType.TEXT ||
                        existing.type == AttributeType.NUMBER
                    ) {
                        existing.defaultValue.orEmpty()
                    } else {
                        ""
                    }
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isEditing = true,
                            title = existing.title.orEmpty(),
                            type = existing.type,
                            listEntries = listEntries,
                            defaultListEntryId = defaultListEntryId,
                            checkboxCheckedLabel = checkedLabel,
                            checkboxUncheckedLabel = uncheckedLabel,
                            defaultValueText = defaultText,
                            defaultValueChecked = defaultChecked,
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isEditing = false,
                            listEntries = listOf(newListEntry()),
                        )
                    }
                }
            } else {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isEditing = false,
                        listEntries = listOf(newListEntry()),
                    )
                }
            }
        }
    }

    private fun newListEntry(value: String = ""): AttributeListEntryItem =
        AttributeListEntryItem(id = nextEntryId.getAndIncrement(), value = value)

    private fun buildInitialListEntries(
        rawListValues: String?,
        rawDefaultValue: String?,
    ): Pair<List<AttributeListEntryItem>, Long?> {
        val parsed = AttributeValueCodec.parseListOptions(rawListValues)
        val existingDefault = rawDefaultValue?.trim()?.takeIf(String::isNotEmpty)
        val initialValues = if (existingDefault != null && existingDefault !in parsed) {
            parsed + existingDefault
        } else {
            parsed
        }
        val entries = if (initialValues.isEmpty()) {
            listOf(newListEntry())
        } else {
            initialValues.map(::newListEntry)
        }
        val defaultEntryId = existingDefault?.let { target ->
            entries.firstOrNull { it.value == target }?.id
        }
        return entries to defaultEntryId
    }

    fun onTitleChanged(value: String) {
        val limited = value.take(AttributeValueCodec.MAX_TITLE_LENGTH)
        _uiState.update { it.copy(title = limited, showTitleError = false) }
    }

    fun onTypeSelected(type: AttributeType) {
        _uiState.update { current ->
            val ensuredEntries = if (type == AttributeType.LIST && current.listEntries.isEmpty()) {
                listOf(newListEntry())
            } else {
                current.listEntries
            }
            current.copy(
                type = type,
                listEntries = ensuredEntries,
                showCheckboxLabelsError = false,
            )
        }
    }

    fun onListEntryValueChanged(entryId: Long, value: String) {
        val cleaned = value.replace(AttributeValueCodec.VALUE_DELIMITER.toString(), "")
        _uiState.update { current ->
            current.copy(
                listEntries = current.listEntries.map { entry ->
                    if (entry.id == entryId) entry.copy(value = cleaned) else entry
                },
                defaultListEntryId = if (cleaned.isBlank() && current.defaultListEntryId == entryId) {
                    null
                } else {
                    current.defaultListEntryId
                },
            )
        }
    }

    fun onListEntryDefaultToggled(entryId: Long) {
        _uiState.update { current ->
            if (current.defaultListEntryId == entryId) {
                current.copy(defaultListEntryId = null)
            } else {
                val target = current.listEntries.firstOrNull { it.id == entryId }
                if (target != null && target.value.isNotBlank()) {
                    current.copy(defaultListEntryId = entryId)
                } else {
                    current
                }
            }
        }
    }

    fun onClearDefaultListEntry() {
        _uiState.update { it.copy(defaultListEntryId = null) }
    }

    fun onAddListEntry() {
        _uiState.update { current ->
            current.copy(listEntries = current.listEntries + newListEntry())
        }
    }

    fun onRemoveListEntry(entryId: Long) {
        _uiState.update { current ->
            current.copy(
                listEntries = current.listEntries.filterNot { it.id == entryId },
                defaultListEntryId = current.defaultListEntryId.takeUnless { it == entryId },
            )
        }
    }

    fun onCheckboxCheckedLabelChanged(value: String) {
        val cleaned = value.replace(AttributeValueCodec.VALUE_DELIMITER.toString(), "")
        _uiState.update {
            it.copy(
                checkboxCheckedLabel = cleaned,
                showCheckboxLabelsError = false,
            )
        }
    }

    fun onCheckboxUncheckedLabelChanged(value: String) {
        val cleaned = value.replace(AttributeValueCodec.VALUE_DELIMITER.toString(), "")
        _uiState.update {
            it.copy(
                checkboxUncheckedLabel = cleaned,
                showCheckboxLabelsError = false,
            )
        }
    }

    fun onDefaultValueTextChanged(value: String) {
        _uiState.update { it.copy(defaultValueText = value) }
    }

    fun onDefaultValueCheckedChanged(checked: Boolean) {
        _uiState.update { it.copy(defaultValueChecked = checked) }
    }

    fun save() {
        val current = _uiState.value
        if (current.isSaving || current.isLoading) return

        val titleInvalid = current.title.trim().isEmpty()
        val checkboxLabelsInvalid = current.type == AttributeType.CHECKBOX &&
            AttributeValueCodec.isCheckboxLabelsPartiallyFilled(
                checkedLabel = current.checkboxCheckedLabel,
                uncheckedLabel = current.checkboxUncheckedLabel,
            )
        if (titleInvalid || checkboxLabelsInvalid) {
            _uiState.update {
                it.copy(
                    showTitleError = titleInvalid,
                    showCheckboxLabelsError = checkboxLabelsInvalid,
                )
            }
            return
        }

        val listValues = when (current.type) {
            AttributeType.LIST -> AttributeValueCodec.encodeListOptions(
                current.listEntries.map(AttributeListEntryItem::value),
            )
            AttributeType.CHECKBOX -> AttributeValueCodec.encodeCheckboxLabels(
                checkedLabel = current.checkboxCheckedLabel,
                uncheckedLabel = current.checkboxUncheckedLabel,
            )
            AttributeType.TEXT,
            AttributeType.NUMBER,
            -> null
        }

        val defaultValue = when (current.type) {
            AttributeType.CHECKBOX -> current.defaultValueChecked.toString()
            AttributeType.LIST -> current.defaultListEntryId
                ?.let { id -> current.listEntries.firstOrNull { it.id == id }?.value }
                ?.let(AttributeValueCodec::sanitizeListOption)
                ?.takeIf(String::isNotEmpty)
            AttributeType.TEXT,
            AttributeType.NUMBER,
            -> current.defaultValueText
        }

        val fields = AttributeEditableFields(
            title = current.title,
            type = current.type,
            listValues = listValues,
            defaultValue = defaultValue,
        )

        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            try {
                if (attributeId != null && current.isEditing) {
                    attributeRepository.updateAttribute(AttributeId(attributeId), fields)
                } else {
                    attributeRepository.createAttribute(fields)
                }
                _uiState.update { it.copy(isSaving = false, isSaved = true) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                _uiState.update { it.copy(isSaving = false) }
            }
        }
    }
}
