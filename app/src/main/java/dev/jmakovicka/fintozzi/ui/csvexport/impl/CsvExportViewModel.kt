package dev.jmakovicka.fintozzi.ui.csvexport.impl

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jmakovicka.fintozzi.data.blotter.BlotterPeriod
import dev.jmakovicka.fintozzi.data.blotter.PeriodPreset
import dev.jmakovicka.fintozzi.data.common.ExportFileNameUtils
import dev.jmakovicka.fintozzi.data.csv.CsvExportSummary
import dev.jmakovicka.fintozzi.data.preferences.AppPreferencesStore
import dev.jmakovicka.fintozzi.data.preferences.FilePickerLocation
import dev.jmakovicka.fintozzi.data.repository.CsvExportRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import javax.inject.Inject

internal sealed interface CsvExportResult {
    data class Success(val summary: CsvExportSummary) : CsvExportResult
    data class Error(val detail: String?) : CsvExportResult
}

internal data class CsvExportUiState(
    val period: BlotterPeriod? = BlotterPeriod.Preset(PeriodPreset.THIS_MONTH),
    val isExporting: Boolean = false,
    val result: CsvExportResult? = null,
)

@HiltViewModel
internal class CsvExportViewModel @Inject constructor(
    private val csvExportRepository: CsvExportRepository,
    private val appPreferencesStore: AppPreferencesStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(CsvExportUiState())
    val uiState: StateFlow<CsvExportUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            appPreferencesStore.loadFilePickerInitialUri(FilePickerLocation.CSV_EXPORT)
        }
    }

    suspend fun loadExportInitialUri(): Uri? =
        appPreferencesStore.loadFilePickerInitialUri(FilePickerLocation.CSV_EXPORT)

    fun selectPeriod(period: BlotterPeriod?) {
        _uiState.update { it.copy(period = period) }
    }

    fun exportToUri(uri: Uri) {
        val state = _uiState.value
        if (state.isExporting) return

        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true, result = null) }
            appPreferencesStore.recordFilePickerLocation(FilePickerLocation.CSV_EXPORT, uri)
            val result = try {
                val firstDayOfWeek = appPreferencesStore.loadFirstDayOfWeek().resolveDayOfWeek()
                val fiscalYearStart = appPreferencesStore.loadFiscalYearStart()
                val summary = csvExportRepository.exportToUri(
                    uri = uri,
                    period = state.period,
                    firstDayOfWeek = firstDayOfWeek,
                    fiscalYearStart = fiscalYearStart,
                )
                CsvExportResult.Success(summary)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                CsvExportResult.Error(e.localizedMessage)
            }
            _uiState.update {
                it.copy(isExporting = false, result = result)
            }
        }
    }

    fun dismissResult() {
        _uiState.update { it.copy(result = null) }
    }

    companion object {
        fun generateExportFileName(now: LocalDateTime = LocalDateTime.now()): String =
            ExportFileNameUtils.generateTimestampedFileName(extension = "csv", now = now)
    }
}
