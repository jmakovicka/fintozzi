package dev.jmakovicka.fintozzi.data.receipt

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.android.gms.tasks.Task
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.ExperimentalGenAiApi
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.Feature
import com.google.mlkit.genai.prompt.GenerateContentRequest
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.PromptPrefix
import com.google.mlkit.genai.prompt.SystemInstruction
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import com.google.mlkit.genai.prompt.generateTypedContentRequest
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Per-editor lifecycle session encapsulating ML Kit Text Recognition v2 and ML Kit GenAI Prompt
 * API (Gemini Nano V3+). Call [close] when the owning ViewModel is cleared.
 */
interface ReceiptScannerSession : AutoCloseable {
    suspend fun checkAvailability(): ReceiptScannerAvailability

    suspend fun scanAndExtract(
        imageUri: Uri,
        context: ReceiptPromptContext,
        onStageChanged: (ReceiptScanStage) -> Unit,
    ): ReceiptExtractionOutcome

    override fun close()
}

/**
 * Factory creating [ReceiptScannerSession] instances tied to a ViewModel's lifecycle.
 */
interface ReceiptScannerSessionFactory {
    fun create(): ReceiptScannerSession
}

@Singleton
class MlKitReceiptScannerSessionFactory @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
) : ReceiptScannerSessionFactory {
    override fun create(): ReceiptScannerSession = MlKitReceiptScannerSession(appContext)
}

internal class MlKitReceiptScannerSession(
    private val appContext: Context,
) : ReceiptScannerSession {

    private val closed = AtomicBoolean(false)

    @Volatile
    private var modelInstance: GenerativeModel? = null

    @Volatile
    private var textRecognizerInstance: TextRecognizer? = null

    private fun getOrCreateModel(): GenerativeModel {
        check(!closed.get()) { "ReceiptScannerSession has been closed" }
        return modelInstance ?: synchronized(this) {
            check(!closed.get()) { "ReceiptScannerSession has been closed" }
            modelInstance ?: Generation.getClient().also { modelInstance = it }
        }
    }

    private fun getOrCreateTextRecognizer(): TextRecognizer {
        check(!closed.get()) { "ReceiptScannerSession has been closed" }
        return textRecognizerInstance ?: synchronized(this) {
            check(!closed.get()) { "ReceiptScannerSession has been closed" }
            textRecognizerInstance
                ?: TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                    .also { textRecognizerInstance = it }
        }
    }

    override suspend fun checkAvailability(): ReceiptScannerAvailability {
        if (closed.get()) return ReceiptScannerAvailability.UNSUPPORTED
        return try {
            val model = getOrCreateModel()
            val status = model.checkStatus()
            if (status == FeatureStatus.UNAVAILABLE) {
                return ReceiptScannerAvailability.UNSUPPORTED
            }
            if (!isAtLeastNano3Supported(model)) {
                return ReceiptScannerAvailability.UNSUPPORTED
            }
            when (status) {
                FeatureStatus.AVAILABLE -> ReceiptScannerAvailability.READY
                FeatureStatus.DOWNLOADABLE, FeatureStatus.DOWNLOADING ->
                    ReceiptScannerAvailability.NEEDS_DOWNLOAD
                else -> ReceiptScannerAvailability.UNSUPPORTED
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "Gemini Nano availability check failed: ${e.message}")
            ReceiptScannerAvailability.UNSUPPORTED
        }
    }

    override suspend fun scanAndExtract(
        imageUri: Uri,
        context: ReceiptPromptContext,
        onStageChanged: (ReceiptScanStage) -> Unit,
    ): ReceiptExtractionOutcome {
        if (closed.get()) return ReceiptExtractionOutcome.ModelUnavailable

        // Step 1: On-device ML Kit Text Recognition v2 (full-resolution OCR)
        onStageChanged(ReceiptScanStage.RECOGNIZING_TEXT)
        val ocrText = try {
            withContext(Dispatchers.IO) {
                recognizeTextFromUri(imageUri)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "ML Kit text recognition failed", e)
            return ReceiptExtractionOutcome.ExtractionFailed(e.message)
        }
        if (ocrText.isBlank()) {
            return ReceiptExtractionOutcome.NoTextRecognized
        }

        // Step 2: Ensure Gemini Nano (>= V3) is downloaded and ready
        val model = try {
            getOrCreateModel()
        } catch (_: Exception) {
            return ReceiptExtractionOutcome.ModelUnavailable
        }

        val readyOutcome = ensureModelReady(model, onStageChanged)
        if (readyOutcome != null) return readyOutcome

        // Step 3: On-device structured extraction via ML Kit Prompt API
        onStageChanged(ReceiptScanStage.EXTRACTING_DETAILS)
        return try {
            extractWithGeminiNano(model, ocrText, context)
        } catch (e: CancellationException) {
            throw e
        } catch (e: GenAiException) {
            Log.w(TAG, "Gemini Nano extraction failed (code=${e.errorCode})", e)
            ReceiptExtractionOutcome.ExtractionFailed(e.message)
        } catch (e: Exception) {
            Log.w(TAG, "Gemini Nano extraction failed", e)
            ReceiptExtractionOutcome.ExtractionFailed(e.message)
        }
    }

    private suspend fun isAtLeastNano3Supported(model: GenerativeModel): Boolean {
        val baseModelName = try {
            model.getBaseModelName()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "getBaseModelName() unavailable: ${e.message}")
            null
        }

        val parsedMajor = GeminiNanoVersionParser.parseMajorVersion(baseModelName)
        if (parsedMajor != null) {
            return parsedMajor >= GeminiNanoVersionParser.MIN_SUPPORTED_NANO_VERSION
        }

        // Fallback when base model name is unversioned or unavailable prior to download:
        // System instructions are documented as requiring Gemini Nano V3 or higher.
        val features = try {
            model.getAvailableFeatures()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "getAvailableFeatures() unavailable: ${e.message}")
            emptyList()
        }
        return Feature.SYSTEM_PROMPT in features
    }

    private suspend fun ensureModelReady(
        model: GenerativeModel,
        onStageChanged: (ReceiptScanStage) -> Unit,
    ): ReceiptExtractionOutcome? {
        val initialStatus = try {
            model.checkStatus()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "checkStatus() failed", e)
            return ReceiptExtractionOutcome.ModelUnavailable
        }

        when (initialStatus) {
            FeatureStatus.UNAVAILABLE -> return ReceiptExtractionOutcome.ModelUnavailable
            FeatureStatus.DOWNLOADABLE, FeatureStatus.DOWNLOADING -> {
                onStageChanged(ReceiptScanStage.DOWNLOADING_MODEL)
                var completed = false
                try {
                    model.download().collect { downloadStatus ->
                        when (downloadStatus) {
                            is DownloadStatus.DownloadStarted ->
                                Log.d(TAG, "Gemini Nano download started (${downloadStatus.bytesToDownload} B)")
                            is DownloadStatus.DownloadProgress ->
                                Log.d(TAG, "Gemini Nano downloaded ${downloadStatus.totalBytesDownloaded} B")
                            DownloadStatus.DownloadCompleted -> {
                                completed = true
                            }
                            is DownloadStatus.DownloadFailed -> {
                                Log.w(TAG, "Gemini Nano download failed", downloadStatus.e)
                                completed = false
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Gemini Nano download threw exception", e)
                    return ReceiptExtractionOutcome.ModelDownloadFailed
                }
                if (!completed && model.checkStatus() != FeatureStatus.AVAILABLE) {
                    return ReceiptExtractionOutcome.ModelDownloadFailed
                }
            }
            FeatureStatus.AVAILABLE -> Unit
        }

        return if (isAtLeastNano3Supported(model)) {
            null
        } else {
            ReceiptExtractionOutcome.ModelUnavailable
        }
    }

    private suspend fun recognizeTextFromUri(imageUri: Uri): String {
        val inputImage = InputImage.fromFilePath(appContext, imageUri)
        val result: Text = getOrCreateTextRecognizer().process(inputImage).awaitResult()
        val lineBoxes = ArrayList<OcrLineBox>()
        for (block in result.textBlocks) {
            for (line in block.lines) {
                val rect = line.boundingBox
                if (rect != null) {
                    lineBoxes.add(
                        OcrLineBox(
                            text = line.text,
                            left = rect.left,
                            top = rect.top,
                            right = rect.right,
                            bottom = rect.bottom,
                        ),
                    )
                } else if (line.text.isNotBlank()) {
                    lineBoxes.add(
                        OcrLineBox(
                            text = line.text,
                            left = 0,
                            top = lineBoxes.size * FALLBACK_LINE_HEIGHT,
                            right = 0,
                            bottom = (lineBoxes.size + 1) * FALLBACK_LINE_HEIGHT,
                        ),
                    )
                }
            }
        }
        return if (lineBoxes.isNotEmpty()) {
            OcrLineLayoutFormatter.formatLines(lineBoxes)
        } else {
            result.text.trim()
        }
    }

    @OptIn(ExperimentalGenAiApi::class)
    private suspend fun extractWithGeminiNano(
        model: GenerativeModel,
        rawOcrText: String,
        initialContext: ReceiptPromptContext,
    ): ReceiptExtractionOutcome {
        val features = try {
            model.getAvailableFeatures()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
        val supportsStructuredOutput = Feature.STRUCTURED_OUTPUT in features
        val supportsSystemPrompt = Feature.SYSTEM_PROMPT in features
        val supportsPrefixCaching = Feature.PREFIX_CACHING in features

        val tokenLimit = try {
            model.getTokenLimit().takeIf { it > 0 } ?: DEFAULT_TOKEN_LIMIT
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DEFAULT_TOKEN_LIMIT
        }
        val maxInputTokens = (tokenLimit - OUTPUT_TOKEN_RESERVE).coerceAtLeast(MIN_INPUT_TOKEN_BUDGET)

        var currentOcr = ReceiptPromptBuilder.trimOcrText(rawOcrText)
        var currentContext = initialContext

        if (supportsStructuredOutput) {
            var typedRequest = generateTypedContentRequest(
                generateContentRequest = buildRequest(
                    ocrText = currentOcr,
                    context = currentContext,
                    supportsSystemPrompt = supportsSystemPrompt,
                    supportsPrefixCaching = supportsPrefixCaching,
                    includeJsonFormatInstructions = false,
                ),
                outputClass = ExtractedReceiptData::class,
            )

            while (true) {
                val tokens = safeCountTypedTokens(model, typedRequest)
                if (tokens == null || tokens <= maxInputTokens) break
                val shrunk = ReceiptPromptBuilder.shrinkStep(currentOcr, currentContext) ?: break
                currentOcr = shrunk.first
                currentContext = shrunk.second
                typedRequest = generateTypedContentRequest(
                    generateContentRequest = buildRequest(
                        ocrText = currentOcr,
                        context = currentContext,
                        supportsSystemPrompt = supportsSystemPrompt,
                        supportsPrefixCaching = supportsPrefixCaching,
                        includeJsonFormatInstructions = false,
                    ),
                    outputClass = ExtractedReceiptData::class,
                )
            }

            try {
                val typedResponse = model.generateContent(typedRequest)
                val parsed = typedResponse.candidates.firstOrNull()?.response
                if (parsed != null) {
                    return ReceiptExtractionOutcome.Success(parsed)
                }
                Log.w(
                    TAG,
                    "Structured output returned null (finishReason=${typedResponse.candidates.firstOrNull()?.finishReason}); falling back to JSON mode",
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: GenAiException) {
                Log.w(TAG, "Structured output error (code=${e.errorCode}); falling back to JSON mode", e)
            }
        }

        // JSON fallback path (used if Structured Output is unavailable or failed schema validation)
        var jsonRequest = buildRequest(
            ocrText = currentOcr,
            context = currentContext,
            supportsSystemPrompt = supportsSystemPrompt,
            supportsPrefixCaching = supportsPrefixCaching,
            includeJsonFormatInstructions = true,
        )
        while (true) {
            val tokens = safeCountTokens(model, jsonRequest)
            if (tokens == null || tokens <= maxInputTokens) break
            val shrunk = ReceiptPromptBuilder.shrinkStep(currentOcr, currentContext) ?: break
            currentOcr = shrunk.first
            currentContext = shrunk.second
            jsonRequest = buildRequest(
                ocrText = currentOcr,
                context = currentContext,
                supportsSystemPrompt = supportsSystemPrompt,
                supportsPrefixCaching = supportsPrefixCaching,
                includeJsonFormatInstructions = true,
            )
        }

        val response = model.generateContent(jsonRequest)
        val rawText = response.candidates.firstOrNull()?.text.orEmpty()
        val parsed = ReceiptPromptBuilder.parseJsonFallback(rawText)
        return if (parsed != null) {
            ReceiptExtractionOutcome.Success(parsed)
        } else {
            ReceiptExtractionOutcome.ExtractionFailed("Could not parse structured response")
        }
    }

    @OptIn(ExperimentalGenAiApi::class)
    private fun buildRequest(
        ocrText: String,
        context: ReceiptPromptContext,
        supportsSystemPrompt: Boolean,
        supportsPrefixCaching: Boolean,
        includeJsonFormatInstructions: Boolean,
    ): GenerateContentRequest {
        val staticPrefixWithInstructions = ReceiptPromptBuilder.buildStaticContextSection(
            context = context,
            includeInstructions = true,
        )
        val usePrefixCaching = supportsPrefixCaching &&
            ReceiptPromptBuilder.wordCount(staticPrefixWithInstructions) >=
            ReceiptPromptBuilder.MIN_PREFIX_WORDS_FOR_CACHING

        // Per ML Kit Prompt API guidelines, do not combine SystemInstruction with PromptPrefix.
        return when {
            usePrefixCaching -> {
                val dynamicPart = ReceiptPromptBuilder.buildDynamicReceiptPart(
                    ocrText = ocrText,
                    includeJsonFormatInstructions = includeJsonFormatInstructions,
                )
                generateContentRequest(TextPart(dynamicPart)) {
                    promptPrefix = PromptPrefix(staticPrefixWithInstructions)
                    temperature = INFERENCE_TEMPERATURE
                    maxOutputTokens = MAX_OUTPUT_TOKENS
                }
            }
            supportsSystemPrompt -> {
                val userPrompt = ReceiptPromptBuilder.buildUserPrompt(
                    ocrText = ocrText,
                    context = context,
                    includeInstructionsInBody = false,
                    includeJsonFormatInstructions = includeJsonFormatInstructions,
                )
                generateContentRequest(
                    SystemInstruction(ReceiptPromptBuilder.SYSTEM_INSTRUCTION),
                    TextPart(userPrompt),
                ) {
                    temperature = INFERENCE_TEMPERATURE
                    maxOutputTokens = MAX_OUTPUT_TOKENS
                }
            }
            else -> {
                val userPrompt = ReceiptPromptBuilder.buildUserPrompt(
                    ocrText = ocrText,
                    context = context,
                    includeInstructionsInBody = true,
                    includeJsonFormatInstructions = includeJsonFormatInstructions,
                )
                generateContentRequest(TextPart(userPrompt)) {
                    temperature = INFERENCE_TEMPERATURE
                    maxOutputTokens = MAX_OUTPUT_TOKENS
                }
            }
        }
    }

    @OptIn(ExperimentalGenAiApi::class)
    private suspend fun <T : Any> safeCountTypedTokens(
        model: GenerativeModel,
        request: com.google.mlkit.genai.prompt.GenerateTypedContentRequest<T>,
    ): Int? = try {
        model.countTokens(request).totalTokens
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.d(TAG, "countTokens(typed) skipped: ${e.message}")
        null
    }

    private suspend fun safeCountTokens(
        model: GenerativeModel,
        request: GenerateContentRequest,
    ): Int? = try {
        model.countTokens(request).totalTokens
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.d(TAG, "countTokens skipped: ${e.message}")
        null
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        synchronized(this) {
            modelInstance?.let {
                try {
                    it.close()
                } catch (_: Exception) {
                }
            }
            modelInstance = null
            textRecognizerInstance?.let {
                try {
                    it.close()
                } catch (_: Exception) {
                }
            }
            textRecognizerInstance = null
        }
    }

    companion object {
        private const val TAG = "MlKitReceiptScanner"
        private const val DEFAULT_TOKEN_LIMIT = 4_000
        private const val OUTPUT_TOKEN_RESERVE = 512
        private const val MIN_INPUT_TOKEN_BUDGET = 1_024
        private const val MAX_OUTPUT_TOKENS = 256
        private const val INFERENCE_TEMPERATURE = 0.1f
        private const val FALLBACK_LINE_HEIGHT = 24
    }
}

private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { continuation ->
    addOnSuccessListener { result ->
        if (continuation.isActive) {
            continuation.resume(result)
        }
    }
    addOnFailureListener { exception ->
        if (continuation.isActive) {
            continuation.resumeWithException(exception)
        }
    }
    addOnCanceledListener {
        continuation.cancel()
    }
}
