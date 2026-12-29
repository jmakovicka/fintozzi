package dev.jmakovicka.fintozzi.ui.common

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch

/**
 * Input parameters for [OpenDocumentWithInitialUri].
 */
data class OpenDocumentRequest(
    val mimeTypes: Array<String>,
    val initialUri: Uri? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is OpenDocumentRequest) return false
        return mimeTypes.contentEquals(other.mimeTypes) && initialUri == other.initialUri
    }

    override fun hashCode(): Int {
        var result = mimeTypes.contentHashCode()
        result = 31 * result + (initialUri?.hashCode() ?: 0)
        return result
    }
}

/**
 * Input parameters for [CreateDocumentWithInitialUri].
 */
data class CreateDocumentRequest(
    val suggestedFileName: String,
    val initialUri: Uri? = null,
)

/**
 * SAF [Intent.ACTION_OPEN_DOCUMENT] contract that optionally hints the starting folder via
 * [DocumentsContract.EXTRA_INITIAL_URI].
 */
class OpenDocumentWithInitialUri : ActivityResultContract<OpenDocumentRequest, Uri?>() {
    override fun createIntent(context: Context, input: OpenDocumentRequest): Intent =
        Intent(Intent.ACTION_OPEN_DOCUMENT)
            .putExtra(Intent.EXTRA_MIME_TYPES, input.mimeTypes)
            .setType("*/*")
            .apply {
                input.initialUri?.let { putExtra(DocumentsContract.EXTRA_INITIAL_URI, it) }
            }

    override fun getSynchronousResult(
        context: Context,
        input: OpenDocumentRequest,
    ): SynchronousResult<Uri?>? = null

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        intent.takeIf { resultCode == Activity.RESULT_OK }?.data
}

/**
 * SAF [Intent.ACTION_CREATE_DOCUMENT] contract that optionally hints the starting folder via
 * [DocumentsContract.EXTRA_INITIAL_URI].
 */
class CreateDocumentWithInitialUri(
    private val mimeType: String,
) : ActivityResultContract<CreateDocumentRequest, Uri?>() {
    override fun createIntent(context: Context, input: CreateDocumentRequest): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT)
            .setType(mimeType)
            .putExtra(Intent.EXTRA_TITLE, input.suggestedFileName)
            .apply {
                input.initialUri?.let { putExtra(DocumentsContract.EXTRA_INITIAL_URI, it) }
            }

    override fun getSynchronousResult(
        context: Context,
        input: CreateDocumentRequest,
    ): SynchronousResult<Uri?>? = null

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        intent.takeIf { resultCode == Activity.RESULT_OK }?.data
}

/**
 * Remembers an [OpenDocumentWithInitialUri] launcher that resolves a feature-specific starting
 * location via [loadInitialUri] before opening the system document picker.
 */
@Composable
fun rememberOpenDocumentLauncher(
    loadInitialUri: suspend () -> Uri?,
    onDocumentSelected: (Uri) -> Unit,
): (Array<String>) -> Unit {
    val coroutineScope = rememberCoroutineScope()
    val currentLoadInitialUri by rememberUpdatedState(loadInitialUri)
    val currentOnDocumentSelected by rememberUpdatedState(onDocumentSelected)
    var isLaunching by remember { mutableStateOf(false) }

    val contract = remember { OpenDocumentWithInitialUri() }
    val launcher = rememberLauncherForActivityResult(contract = contract) { uri ->
        if (uri != null) {
            currentOnDocumentSelected(uri)
        }
    }

    return remember(coroutineScope, launcher) {
        { mimeTypes ->
            if (!isLaunching) {
                isLaunching = true
                coroutineScope.launch {
                    try {
                        val initialUri = currentLoadInitialUri()
                        launcher.launch(
                            OpenDocumentRequest(
                                mimeTypes = mimeTypes,
                                initialUri = initialUri,
                            ),
                        )
                    } finally {
                        isLaunching = false
                    }
                }
            }
        }
    }
}

/**
 * Remembers a [CreateDocumentWithInitialUri] launcher that resolves a feature-specific starting
 * location via [loadInitialUri] before opening the system document picker.
 */
@Composable
fun rememberCreateDocumentLauncher(
    mimeType: String,
    loadInitialUri: suspend () -> Uri?,
    onDocumentCreated: (Uri) -> Unit,
): (String) -> Unit {
    val coroutineScope = rememberCoroutineScope()
    val currentLoadInitialUri by rememberUpdatedState(loadInitialUri)
    val currentOnDocumentCreated by rememberUpdatedState(onDocumentCreated)
    var isLaunching by remember { mutableStateOf(false) }

    val contract = remember(mimeType) { CreateDocumentWithInitialUri(mimeType) }
    val launcher = rememberLauncherForActivityResult(contract = contract) { uri ->
        if (uri != null) {
            currentOnDocumentCreated(uri)
        }
    }

    return remember(coroutineScope, launcher) {
        { suggestedFileName ->
            if (!isLaunching) {
                isLaunching = true
                coroutineScope.launch {
                    try {
                        val initialUri = currentLoadInitialUri()
                        launcher.launch(
                            CreateDocumentRequest(
                                suggestedFileName = suggestedFileName,
                                initialUri = initialUri,
                            ),
                        )
                    } finally {
                        isLaunching = false
                    }
                }
            }
        }
    }
}
