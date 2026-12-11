package com.lfmlocal.app.ui

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lfmlocal.app.inference.LlamaBridge
import com.lfmlocal.core.download.ModelDownloadService
import com.lfmlocal.core.download.ModelDownloader
import com.lfmlocal.core.model.ChatMsg
import com.lfmlocal.core.model.LfmModel
import com.lfmlocal.core.model.ModelCatalog
import com.lfmlocal.core.storage.AppPreferences
import com.lfmlocal.core.storage.ChatHistoryStorage
import com.lfmlocal.core.storage.GgufScanner
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class ModelDownloadProgress(
    val modelId: String,
    val modelLabel: String = "",
    val fraction: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val isRunning: Boolean = false,
    val isDone: Boolean = false,
    val error: String? = null
)

class ChatViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        fun calculateInferenceThreads(): Int {
            val cores = Runtime.getRuntime().availableProcessors()
            return when {
                cores >= 8 -> 4
                cores >= 6 -> 4
                cores >= 4 -> 3
                else -> maxOf(1, cores)
            }
        }

        fun calculatePrefillThreads(): Int {
            val cores = Runtime.getRuntime().availableProcessors()
            // Cap to 4 prime/big threads so slow LITTLE cores don't cause OpenMP barrier stalls
            return when {
                cores >= 8 -> 4
                cores >= 6 -> 4
                else -> maxOf(2, cores)
            }
        }
    }

    data class BenchmarkResult(
        val cpuTokPerSec: Float,
        val cpuTtftMs: Long,
        val gpuTokPerSec: Float?,
        val gpuTtftMs: Long?,
        val recommendedBackend: String,
        val summary: String
    )

    private val scanManager = ModelScanManager(application)
    private val inferenceCoordinator = InferenceCoordinator()

    var messages by mutableStateOf(listOf<ChatMsg>())
        private set
    var streamingText by mutableStateOf("")
        private set
    var isGenerating by mutableStateOf(false)
        private set
    var isLoadingModel by mutableStateOf(false)
        private set
    var activeDownload by mutableStateOf<ModelDownloadProgress?>(null)
        private set
    var status by mutableStateOf("Ready to chat offline.")
        private set
    var selectedModel by mutableStateOf<LfmModel>(
        AppPreferences.getSelectedModelId(application)?.let { savedId ->
            ModelCatalog.models.find { it.id == savedId }
        } ?: ModelCatalog.models.first { it.recommended }
    )
        private set
    var modelFile: File? by mutableStateOf(null)
        private set
    var customModels by mutableStateOf(listOf<LfmModel>())
        private set
    var downloadedModelIds by mutableStateOf<Set<String>>(emptySet())
        private set
    var activeContextTokens by mutableStateOf(AppPreferences.getContextWindowSize(application, 2048))
        private set
    var modelsFolderName by mutableStateOf("Download/FireLM")
        private set
    var hasStoragePermission by mutableStateOf(false)
        private set
    var isSyncingModels by mutableStateOf(false)
        private set
    var deviceRamInfo by mutableStateOf("Calculating…")
        private set

    private val modelMutex = Mutex()
    private val ioScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var activePfd: ParcelFileDescriptor? = null
    private var directDownloadJob: Job? = null
    private var vmWakeLock: PowerManager.WakeLock? = null
    private var genJob: Job? = null

    // Hardware & Inference tuning (Persisted)
    var computeBackend by mutableStateOf(AppPreferences.getComputeBackend(application, "GPU"))
        private set
    var gpuLayers by mutableStateOf(AppPreferences.getGpuLayers(application, 32))
        private set
    var contextWindowSize by mutableStateOf(AppPreferences.getContextWindowSize(application, 2048))
        private set
    var cpuThreads by mutableStateOf(AppPreferences.getCpuThreads(application, calculateInferenceThreads()))
        private set
    var cpuThreadsBatch by mutableStateOf(AppPreferences.getCpuThreadsBatch(application, calculatePrefillThreads()))
        private set
    var kvCacheType by mutableStateOf(AppPreferences.getKvCacheType(application, "Q8_0"))
        private set
    var speculativeDecoding by mutableStateOf(AppPreferences.isSpeculativeDecoding(application, true))
        private set
    var sustainedPerformanceMode by mutableStateOf(AppPreferences.getSustainedPerformance(application, true))
        private set

    // Hardware Benchmark State
    var isBenchmarking by mutableStateOf(false)
        private set
    var benchmarkStatus by mutableStateOf("")
        private set
    var benchmarkResult by mutableStateOf<BenchmarkResult?>(null)
        private set

    // LM Studio System Prompt Deck
    var systemPromptEnabled by mutableStateOf(AppPreferences.isSystemPromptEnabled(application, false))
        private set
    var systemPrompt by mutableStateOf(AppPreferences.getSystemPrompt(application, "Be direct, factual, and concise."))
        private set

    // Generation knobs (Persisted)
    var temperature by mutableStateOf(AppPreferences.getTemperature(application, 0.7f))
        private set
    var topP by mutableStateOf(AppPreferences.getTopP(application, 0.95f))
        private set
    var repeatPenalty by mutableStateOf(AppPreferences.getRepeatPenalty(application, 1.05f))
        private set
    var maxTokens by mutableStateOf(AppPreferences.getMaxTokens(application, 512))
        private set

    // Appearance (System, Dark, Light)
    var themeMode by mutableStateOf(AppPreferences.getThemeMode(application, "dark"))
        private set

    val downloadingModelId: String? get() = activeDownload?.takeIf { it.isRunning }?.modelId
    val downloadingModelLabel: String? get() = activeDownload?.takeIf { it.isRunning }?.modelLabel
    val isDownloading: Boolean get() = activeDownload?.isRunning == true
    val downloadFraction: Float? get() = activeDownload?.takeIf { it.isRunning }?.fraction

    fun isModelDownloading(modelId: String): Boolean =
        activeDownload?.isRunning == true && activeDownload?.modelId == modelId

    fun getDownloadProgress(modelId: String): Float? =
        if (isModelDownloading(modelId)) activeDownload?.fraction else null

    fun getDownloadInfo(modelId: String): ModelDownloadProgress? =
        if (activeDownload?.modelId == modelId) activeDownload else null

    val isModelLoaded: Boolean get() = inferenceCoordinator.isLoaded
    val isModelLoading: Boolean get() = isLoadingModel
    val busy: Boolean get() = isGenerating || isLoadingModel

    init {
        val savedId = AppPreferences.getSelectedModelId(application)
        if (savedId != null) {
            AppPreferences.getImportedSafModels(application).find { it.id == savedId }?.let {
                selectedModel = it
            }
        }
        viewModelScope.launch {
            val loadedMsgs = withContext(Dispatchers.IO) { ChatHistoryStorage.loadMessages(application) }
            messages = loadedMsgs
        }
        checkStoragePermission()
        refreshDeviceRamInfo()
        refreshCustomModels()
        refreshLocalState()
        observeDownloadService()
    }

    private fun observeDownloadService() {
        viewModelScope.launch {
            ModelDownloadService.downloadStatus.collect { active ->
                if (active.modelId.isNotBlank()) {
                    if (active.isRunning) {
                        activeDownload = ModelDownloadProgress(
                            modelId = active.modelId,
                            modelLabel = active.modelLabel,
                            fraction = active.state.fraction,
                            downloadedBytes = active.state.downloadedBytes,
                            totalBytes = active.state.totalBytes,
                            isRunning = true
                        )
                        val pct = (active.state.fraction * 100).toInt()
                        val mbDown = active.state.downloadedBytes / (1024 * 1024)
                        val mbTotal = active.state.totalBytes / (1024 * 1024)
                        status = "Downloading ${active.modelLabel} ($pct% · $mbDown/$mbTotal MB)…"
                    } else if (active.state.done) {
                        val finishedModelId = active.modelId
                        activeDownload = null
                        refreshLocalState()
                        val finishedModel = ModelCatalog.models.find { it.id == finishedModelId }
                        status = "Ready — ${finishedModel?.label ?: finishedModelId} · 100% offline"
                        if (selectedModel.id == finishedModelId) {
                            loadModelForSelected()
                        }
                    } else if (active.state.error != null) {
                        activeDownload = null
                        status = "Download error: ${active.state.error}"
                    }
                } else if (!active.isRunning) {
                    if (directDownloadJob == null) {
                        activeDownload = null
                    }
                }
            }
        }
    }

    fun checkStoragePermission(): Boolean {
        val granted = scanManager.checkStoragePermission()
        hasStoragePermission = granted
        return granted
    }

    fun isModelDownloaded(model: LfmModel): Boolean {
        if (model.isCustom) return true
        return model.id in downloadedModelIds
    }

    fun updateSystemPrompt(prompt: String) {
        systemPrompt = prompt
        AppPreferences.saveSystemPrompt(getApplication(), prompt)
    }

    fun updateSystemPromptEnabled(enabled: Boolean) {
        systemPromptEnabled = enabled
        AppPreferences.saveSystemPromptEnabled(getApplication(), enabled)
    }

    private var userEjectedModel = false

    fun updateThemeMode(mode: String) {
        themeMode = mode
        AppPreferences.saveThemeMode(getApplication(), mode)
    }

    fun loadCurrentModel() {
        if (busy || isModelLoaded) return
        userEjectedModel = false
        if (GgufScanner.isDownloaded(getApplication(), selectedModel)) {
            loadModelForSelected()
        }
    }

    fun ejectModel() {
        userEjectedModel = true
        if (isGenerating) stop()
        viewModelScope.launch {
            modelMutex.withLock {
                freeModelLocked()
                modelFile = null
                status = "Model ejected from RAM. Ready to load."
            }
        }
    }

    fun updateTemperature(value: Float) {
        temperature = value
        AppPreferences.saveTemperature(getApplication(), value)
    }

    fun updateTopP(value: Float) {
        topP = value
        AppPreferences.saveTopP(getApplication(), value)
    }

    fun updateRepeatPenalty(value: Float) {
        repeatPenalty = value
        AppPreferences.saveRepeatPenalty(getApplication(), value)
    }

    fun updateMaxTokens(value: Int) {
        maxTokens = value
        AppPreferences.saveMaxTokens(getApplication(), value)
    }

    fun updateSustainedPerformance(enabled: Boolean) {
        sustainedPerformanceMode = enabled
        AppPreferences.saveSustainedPerformance(getApplication(), enabled)
    }

    fun selectKvCacheType(type: String) {
        if (kvCacheType == type) return
        kvCacheType = type
        AppPreferences.saveKvCacheType(getApplication(), type)
        reloadModelWithNewSettings()
    }

    fun updateSpeculativeDecoding(enabled: Boolean) {
        speculativeDecoding = enabled
        AppPreferences.saveSpeculativeDecoding(getApplication(), enabled)
    }

    fun selectCpuThreadsBatch(threads: Int) {
        if (cpuThreadsBatch == threads) return
        cpuThreadsBatch = threads
        AppPreferences.saveCpuThreadsBatch(getApplication(), threads)
        reloadModelWithNewSettings()
    }

    fun selectModel(m: LfmModel) {
        if (selectedModel.id == m.id && isModelLoaded) return
        userEjectedModel = false
        AppPreferences.saveSelectedModelId(getApplication(), m.id)
        if (isGenerating) stop()
        selectedModel = m
        modelFile = null

        viewModelScope.launch {
            modelMutex.withLock {
                freeModelLocked()
                val downloaded = withContext(Dispatchers.IO) {
                    GgufScanner.isDownloaded(getApplication(), m)
                }
                if (downloaded) {
                    loadModelForSelectedLocked()
                } else {
                    status = "Selected ${m.label}. Tap Download to save locally."
                }
            }
        }
    }

    fun refreshLocalState() {
        checkStoragePermission()
        refreshDeviceRamInfo()
        refreshCustomModels()
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val downloadedIds = withContext(Dispatchers.IO) { scanManager.getDownloadedModelIds() }
            downloadedModelIds = downloadedIds

            val selectedDownloaded = withContext(Dispatchers.IO) {
                GgufScanner.isDownloaded(ctx, selectedModel)
            }
            if (selectedDownloaded) {
                if (modelFile == null && selectedModel.customFilePath != null) {
                    modelFile = File(selectedModel.customFilePath!!)
                } else if (modelFile == null && selectedModel.customUriString == null) {
                    modelFile = withContext(Dispatchers.IO) { GgufScanner.destFile(ctx, selectedModel) }
                }
                if (!isModelLoaded && !busy && !userEjectedModel) {
                    loadModelForSelected()
                }
            }
        }
    }

    fun refreshCustomModels() {
        checkStoragePermission()
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            isSyncingModels = true

            val detectedList = withContext(Dispatchers.IO) {
                val fsModels = scanManager.scanCustomModels()
                val safModels = AppPreferences.getImportedSafModels(ctx).filter { saf ->
                    try {
                        saf.customUriString?.let { GgufScanner.isValidGguf(ctx, Uri.parse(it)) } ?: false
                    } catch (_: Throwable) {
                        false
                    }
                }
                val existingIds = fsModels.map { it.id }.toSet()
                safModels.filter { it.id !in existingIds } + fsModels
            }

            customModels = detectedList
            isSyncingModels = false
            val savedId = AppPreferences.getSelectedModelId(ctx)
            if (savedId != null && selectedModel.id != savedId) {
                val customMatch = detectedList.find { it.id == savedId }
                if (customMatch != null) {
                    selectModel(customMatch)
                }
            }
        }
    }

    fun startDownload(targetModel: LfmModel = selectedModel) {
        if (targetModel.isCustom) return
        if (isDownloading) {
            val current = downloadingModelLabel ?: "Another model"
            status = "$current is already downloading. Cancel or wait for it to finish."
            return
        }
        status = "Initializing download for ${targetModel.label}…"
        activeDownload = ModelDownloadProgress(
            modelId = targetModel.id,
            modelLabel = targetModel.label,
            fraction = 0f,
            totalBytes = if (targetModel.exactBytes > 0L) targetModel.exactBytes else targetModel.sizeMb * 1024L * 1024L,
            isRunning = true
        )
        val startedForeground = ModelDownloadService.startDownload(getApplication(), targetModel.id)
        if (!startedForeground) {
            runDirectDownload(targetModel)
        }
    }

    private fun runDirectDownload(model: LfmModel) {
        directDownloadJob?.cancel()
        val ctx = getApplication<Application>()
        try {
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
            vmWakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LfmLocal:DirectDownloadWakeLock")?.apply {
                acquire(30 * 60 * 1000L)
            }
        } catch (_: Exception) {}

        activeDownload = ModelDownloadProgress(
            modelId = model.id,
            modelLabel = model.label,
            fraction = 0f,
            totalBytes = if (model.exactBytes > 0L) model.exactBytes else model.sizeMb * 1024L * 1024L,
            isRunning = true
        )
        status = "Downloading ${model.label}…"

        directDownloadJob = viewModelScope.launch(Dispatchers.IO) {
            val result = ModelDownloader.download(ctx, model) { st ->
                val active = com.lfmlocal.core.download.ActiveDownload(
                    modelId = model.id,
                    modelLabel = model.label,
                    state = st,
                    isRunning = !st.done && st.error == null
                )
                ModelDownloadService.updateProgress(active)
                viewModelScope.launch(Dispatchers.Main) {
                    activeDownload = ModelDownloadProgress(
                        modelId = model.id,
                        modelLabel = model.label,
                        fraction = st.fraction,
                        downloadedBytes = st.downloadedBytes,
                        totalBytes = st.totalBytes,
                        isRunning = !st.done && st.error == null
                    )
                    val pct = (st.fraction * 100).toInt()
                    val mbDown = st.downloadedBytes / (1024 * 1024)
                    val mbTotal = st.totalBytes / (1024 * 1024)
                    status = "Downloading ${model.label} ($pct% · $mbDown/$mbTotal MB)…"
                }
            }

            withContext(Dispatchers.Main) {
                try {
                    if (vmWakeLock?.isHeld == true) vmWakeLock?.release()
                } catch (_: Exception) {}
                activeDownload = null

                result.onSuccess { file ->
                    refreshLocalState()
                    status = "Ready — ${model.label} · 100% offline"
                    if (selectedModel.id == model.id) {
                        modelFile = file
                        loadModelForSelected()
                    }
                }.onFailure { err ->
                    status = "Download error: ${err.message}"
                }
            }
        }
    }

    fun cancelDownload(modelId: String? = null) {
        directDownloadJob?.cancel()
        directDownloadJob = null
        try {
            if (vmWakeLock?.isHeld == true) vmWakeLock?.release()
        } catch (_: Exception) {}
        ModelDownloadService.cancelDownload(getApplication())
        activeDownload = null
        status = "Download cancelled."
    }

    fun importCustomGguf(uri: Uri, displayName: String) {
        if (busy) return
        status = "Validating $displayName…"
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val isValid = withContext(Dispatchers.IO) { GgufScanner.isValidGguf(ctx, uri) }
            if (!isValid) {
                status = "Failed to import: selected file is not a valid GGUF model."
                return@launch
            }

            val zeroCopyResult = withContext(Dispatchers.IO) {
                try {
                    val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                    ctx.contentResolver.takePersistableUriPermission(uri, takeFlags)
                } catch (_: Throwable) { }

                val pfd = try { ctx.contentResolver.openFileDescriptor(uri, "r") } catch (_: Throwable) { null }
                val sizeBytes = pfd?.statSize ?: 0L
                val canOpenPfd = pfd != null
                try { pfd?.close() } catch (_: Throwable) { }
                if (canOpenPfd) sizeBytes else -1L
            }

            if (zeroCopyResult >= 0L) {
                val custom = ModelCatalog.createCustomModelFromDoc(displayName, zeroCopyResult, uri)
                withContext(Dispatchers.IO) {
                    val existing = AppPreferences.getImportedSafModels(ctx).filterNot { it.id == custom.id }
                    AppPreferences.saveImportedSafModels(ctx, listOf(custom) + existing)
                }
                refreshCustomModels()
                selectModel(custom)
                status = "Imported $displayName (zero-copy). Ready to load."
            } else {
                val result = ModelDownloader.importUri(ctx, uri, displayName)
                result.onSuccess { importedFile ->
                    refreshCustomModels()
                    val custom = ModelCatalog.createCustomModel(importedFile)
                    selectModel(custom)
                    status = "Imported ${importedFile.name}. Ready to load."
                }.onFailure { err ->
                    status = "Failed to import: ${err.message}"
                }
            }
        }
    }

    fun selectComputeBackend(backend: String) {
        if (computeBackend == backend) return
        computeBackend = backend
        gpuLayers = if (backend == "GPU") 32 else 0
        AppPreferences.saveComputeBackend(getApplication(), backend)
        AppPreferences.saveGpuLayers(getApplication(), gpuLayers)
        reloadModelWithNewSettings()
    }

    fun selectContextSize(size: Int) {
        if (contextWindowSize == size) return
        contextWindowSize = size
        AppPreferences.saveContextWindowSize(getApplication(), size)
        reloadModelWithNewSettings()
    }

    fun selectThreads(threads: Int) {
        if (cpuThreads == threads) return
        cpuThreads = threads
        AppPreferences.saveCpuThreads(getApplication(), threads)
        reloadModelWithNewSettings()
    }

    fun selectGpuOffloadLayers(layers: Int) {
        if (gpuLayers == layers) return
        gpuLayers = layers
        AppPreferences.saveGpuLayers(getApplication(), layers)
        if (computeBackend == "GPU") {
            reloadModelWithNewSettings()
        }
    }

    fun reloadModelWithNewSettings() {
        if (busy) return
        viewModelScope.launch {
            modelMutex.withLock {
                freeModelLocked()
                loadModelForSelectedLocked()
            }
        }
    }

    private suspend fun loadModelForSelectedLocked(): Boolean {
        val m = selectedModel
        if (isModelLoaded) return true
        isLoadingModel = true
        val requestedGpu = if (computeBackend == "GPU") (if (gpuLayers > 0) gpuLayers else 32) else 0
        status = if (requestedGpu > 0) "Loading ${m.label} (GPU default with CPU fallback)…" else "Loading ${m.label} into memory (CPU)…"

        val modelPath = withContext(Dispatchers.IO) {
            try {
                activePfd?.close()
            } catch (_: Throwable) { }
            activePfd = null

            scanManager.resolveModelPath(m) { pfd ->
                activePfd = pfd
            }
        }

        if (modelPath == null) {
            isLoadingModel = false
            status = "Model file not found. Please sync or download again."
            return false
        }

        if (modelFile == null && m.customUriString == null) {
            modelFile = File(m.customFilePath ?: modelPath)
        }

        val loadResult = inferenceCoordinator.loadModel(
            modelPath = modelPath,
            contextWindowSize = contextWindowSize,
            cpuThreads = cpuThreads,
            cpuThreadsBatch = cpuThreadsBatch,
            requestedGpuLayers = requestedGpu,
            kvCacheType = if (kvCacheType == "Q4_0") 4 else 8
        )

        isLoadingModel = false
        if (loadResult.isSuccess) {
            activeContextTokens = loadResult.contextSize
            val actualGpu = loadResult.actualGpuLayers

            val backendDesc = when {
                actualGpu > 0 -> {
                    computeBackend = "GPU"
                    gpuLayers = actualGpu
                    "GPU Accelerated ($actualGpu layers)"
                }
                requestedGpu > 0 -> {
                    computeBackend = "CPU"
                    gpuLayers = 0
                    "CPU (KleidiAI NEON · Auto-offloaded from GPU)"
                }
                else -> {
                    computeBackend = "CPU"
                    gpuLayers = 0
                    "CPU (KleidiAI NEON Optimized)"
                }
            }
            status = "Ready — ${selectedModel.label} · $backendDesc"
            if (messages.isEmpty()) {
                val welcome = listOf(
                    ChatMsg(
                        role = "assistant",
                        text = "Ready! Running ${selectedModel.label} offline on your device ($backendDesc). Ask me anything."
                    )
                )
                messages = welcome
                persistMessagesAsync(welcome)
            }
            return true
        } else {
            try { activePfd?.close() } catch (_: Throwable) { }
            activePfd = null
            status = loadResult.errorMessage ?: "Could not load model."
            return false
        }
    }

    private fun loadModelForSelected() {
        if (busy) return
        viewModelScope.launch {
            modelMutex.withLock {
                loadModelForSelectedLocked()
            }
        }
    }

    private fun persistMessagesAsync(snapshot: List<ChatMsg>) {
        val ctx = getApplication<Application>()
        ioScope.launch {
            ChatHistoryStorage.saveMessages(ctx, snapshot)
        }
    }

    fun send(userText: String) {
        val text = userText.trim()
        if (text.isEmpty() || busy) return

        val updatedWithUser = messages + ChatMsg(role = "user", text = text)
        messages = updatedWithUser
        persistMessagesAsync(updatedWithUser)
        streamingText = ""
        isGenerating = true

        val activeSystemPrompt = if (systemPromptEnabled && systemPrompt.isNotBlank()) systemPrompt.trim() else ""
        val history = updatedWithUser.dropLast(1).takeLast(8).map { it.role to it.text }
        val prompt = LlamaBridge.buildPrompt(
            family = selectedModel.family,
            modelFileName = selectedModel.file,
            system = activeSystemPrompt,
            history = history,
            user = text
        )

        genJob = viewModelScope.launch {
            val tokenChannel = Channel<String>(Channel.UNLIMITED)
            val collectorJob = launch {
                val batchBuf = StringBuilder()
                for (piece in tokenChannel) {
                    if (!isGenerating) break
                    batchBuf.append(piece)
                    // Drain any immediately queued tokens to coalesce Compose recompositions
                    while (true) {
                        val extra = tokenChannel.tryReceive().getOrNull() ?: break
                        batchBuf.append(extra)
                    }
                    streamingText += batchBuf.toString()
                    batchBuf.clear()
                    // ~20Hz UI cadence prevents 400ms Main-thread layout thrashing during fast decode
                    delay(45)
                }
            }

            try {
                val outResult = modelMutex.withLock {
                    if (!isModelLoaded) {
                        userEjectedModel = false
                        val loaded = loadModelForSelectedLocked()
                        if (!loaded) {
                            return@withLock null
                        }
                    }

                    status = "Thinking on-device…"
                    val startTime = System.currentTimeMillis()
                    var firstTokenTime = 0L
                    var tokenCount = 0
                    var reportedTps: Float? = null
                    var reportedTtft: Long? = null

                    val out = inferenceCoordinator.generateStreaming(
                        prompt = prompt,
                        maxTokens = maxTokens,
                        temp = temperature,
                        topP = topP,
                        repeatPenalty = repeatPenalty,
                        speculative = speculativeDecoding,
                        onMetrics = { tps, ttft ->
                            reportedTps = tps
                            reportedTtft = ttft
                        },
                        onToken = { piece ->
                            if (tokenCount == 0) {
                                firstTokenTime = System.currentTimeMillis()
                            }
                            tokenCount++
                            tokenChannel.trySend(piece)
                        }
                    )

                    val totalElapsedSec = (System.currentTimeMillis() - startTime) / 1000.0
                    val ttftMs = reportedTtft ?: if (firstTokenTime > 0) (firstTokenTime - startTime) else null
                    val decodeDurationSec = if (firstTokenTime > 0) (System.currentTimeMillis() - firstTokenTime) / 1000.0 else totalElapsedSec
                    val decodeTokens = if (tokenCount > 1) tokenCount - 1 else tokenCount

                    val speedInfo = when {
                        reportedTps != null && reportedTps!! > 0f -> {
                            if (ttftMs != null && ttftMs > 0) {
                                String.format(Locale.US, "%.1f tok/s · TTFT %dms", reportedTps!!, ttftMs)
                            } else {
                                String.format(Locale.US, "%.1f tok/s", reportedTps!!)
                            }
                        }
                        tokenCount > 0 && decodeDurationSec > 0.05 -> {
                            val tokPerSec = decodeTokens / decodeDurationSec
                            if (ttftMs != null && ttftMs > 0) {
                                String.format(Locale.US, "%.1f tok/s · TTFT %dms", tokPerSec, ttftMs)
                            } else {
                                String.format(Locale.US, "%.1f tok/s", tokPerSec)
                            }
                        }
                        else -> null
                    }
                    out to speedInfo
                }

                tokenChannel.close()
                collectorJob.join()

                if (outResult == null) {
                    isGenerating = false
                    return@launch
                }

                val (out, speedInfo) = outResult
                val final = out.ifBlank { streamingText }.trim()
                if (isGenerating) {
                    val updated = messages + ChatMsg(
                        role = "assistant",
                        text = final.ifEmpty { "(no response)" },
                        speedStats = speedInfo
                    )
                    messages = updated
                    persistMessagesAsync(updated)
                    status = "Ready — 100% offline"
                }
            } finally {
                tokenChannel.close()
                collectorJob.cancel()
                streamingText = ""
                isGenerating = false
            }
        }
    }

    fun stop() {
        isGenerating = false
        inferenceCoordinator.requestStop()
        genJob?.cancel()
        genJob = null
        if (streamingText.isNotBlank()) {
            val updated = messages + ChatMsg(role = "assistant", text = streamingText.trim() + " (stopped)")
            messages = updated
            persistMessagesAsync(updated)
        } else if (messages.lastOrNull()?.role == "user") {
            val updated = messages + ChatMsg(role = "assistant", text = "_(Generation stopped before first token)_")
            messages = updated
            persistMessagesAsync(updated)
        }
        streamingText = ""
        status = "Generation stopped."
    }

    fun regenerateLastResponse() {
        if (busy) return
        val lastUserIdx = messages.indexOfLast { it.role == "user" }
        if (lastUserIdx < 0) return
        val promptText = messages[lastUserIdx].text
        messages = messages.take(lastUserIdx)
        send(promptText)
    }

    fun clearChat() {
        stop()
        messages = emptyList()
        val ctx = getApplication<Application>()
        ioScope.launch {
            ChatHistoryStorage.clear(ctx)
        }
        viewModelScope.launch {
            modelMutex.withLock {
                inferenceCoordinator.resetContext()
            }
        }
        status = "Conversation cleared & context cache reset."
    }

    fun deleteModel(model: LfmModel) {
        if (isGenerating) stop()
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            modelMutex.withLock {
                if (selectedModel.id == model.id) {
                    freeModelLocked()
                    modelFile = null
                }
                withContext(Dispatchers.IO) {
                    try {
                        if (model.customUriString != null) {
                            val remaining = AppPreferences.getImportedSafModels(ctx).filterNot { it.id == model.id }
                            AppPreferences.saveImportedSafModels(ctx, remaining)
                            val uri = Uri.parse(model.customUriString)
                            try {
                                ctx.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            } catch (_: Throwable) { }
                        } else if (model.customFilePath != null) {
                            File(model.customFilePath!!).delete()
                        } else {
                            val target = GgufScanner.destFile(ctx, model)
                            if (target.exists()) target.delete()
                        }
                    } catch (_: Throwable) { }
                }
                refreshLocalState()
                status = "Model removed."
            }
        }
    }

    private suspend fun freeModelLocked() {
        inferenceCoordinator.freeModel()
        try {
            activePfd?.close()
        } catch (_: Throwable) { }
        activePfd = null
    }

    fun runSocBenchmark() {
        if (busy || isBenchmarking) return
        val m = selectedModel
        if (!GgufScanner.isDownloaded(getApplication(), m)) {
            status = "Please download ${m.label} first to run the SoC benchmark."
            return
        }

        isBenchmarking = true
        benchmarkResult = null
        benchmarkStatus = "Initializing SoC benchmark..."

        viewModelScope.launch {
            modelMutex.withLock {
                try {
                    freeModelLocked()

                    val modelPath = withContext(Dispatchers.IO) {
                        scanManager.resolveModelPath(m) { pfd -> activePfd = pfd }
                    } ?: run {
                        benchmarkStatus = "Failed to locate model file."
                        isBenchmarking = false
                        return@withLock
                    }

                    val testPrompt = LlamaBridge.buildPrompt(
                        family = m.family,
                        modelFileName = m.file,
                        system = "Be brief.",
                        history = emptyList(),
                        user = "Name three planets in our solar system."
                    )

                    // 1. Benchmark CPU (KleidiAI NEON)
                    benchmarkStatus = "Phase 1/2: Benchmarking CPU (KleidiAI NEON)..."
                    var cpuTps = 0f
                    var cpuTtft = 0L

                    val cpuLoad = inferenceCoordinator.loadModel(
                        modelPath = modelPath,
                        contextWindowSize = 512,
                        cpuThreads = calculateInferenceThreads(),
                        cpuThreadsBatch = calculatePrefillThreads(),
                        requestedGpuLayers = 0,
                        kvCacheType = 4
                    )

                    if (cpuLoad.isSuccess) {
                        val startCpu = System.currentTimeMillis()
                        var firstTokCpu = 0L
                        var tokCountCpu = 0
                        inferenceCoordinator.generateStreaming(
                            prompt = testPrompt,
                            maxTokens = 32,
                            temp = 0.1f,
                            topP = 0.9f,
                            repeatPenalty = 1.05f,
                            speculative = false,
                            onMetrics = { tps, ttft ->
                                cpuTps = tps
                                cpuTtft = ttft
                            },
                            onToken = {
                                if (tokCountCpu == 0) firstTokCpu = System.currentTimeMillis()
                                tokCountCpu++
                            }
                        )
                        if (cpuTps <= 0f && tokCountCpu > 1) {
                            val dur = (System.currentTimeMillis() - firstTokCpu) / 1000.0
                            cpuTps = ((tokCountCpu - 1) / dur).toFloat()
                            cpuTtft = firstTokCpu - startCpu
                        }
                        inferenceCoordinator.freeModel()
                    }

                    // 2. Benchmark GPU (Vulkan)
                    benchmarkStatus = "Phase 2/2: Benchmarking GPU (Vulkan)..."
                    var gpuTps: Float? = null
                    var gpuTtft: Long? = null

                    val gpuLoad = inferenceCoordinator.loadModel(
                        modelPath = modelPath,
                        contextWindowSize = 512,
                        cpuThreads = calculateInferenceThreads(),
                        cpuThreadsBatch = calculatePrefillThreads(),
                        requestedGpuLayers = 64,
                        kvCacheType = 4
                    )

                    if (gpuLoad.isSuccess && gpuLoad.actualGpuLayers > 0) {
                        val startGpu = System.currentTimeMillis()
                        var firstTokGpu = 0L
                        var tokCountGpu = 0
                        inferenceCoordinator.generateStreaming(
                            prompt = testPrompt,
                            maxTokens = 32,
                            temp = 0.1f,
                            topP = 0.9f,
                            repeatPenalty = 1.05f,
                            speculative = false,
                            onMetrics = { tps, ttft ->
                                gpuTps = tps
                                gpuTtft = ttft
                            },
                            onToken = {
                                if (tokCountGpu == 0) firstTokGpu = System.currentTimeMillis()
                                tokCountGpu++
                            }
                        )
                        if ((gpuTps == null || gpuTps!! <= 0f) && tokCountGpu > 1) {
                            val dur = (System.currentTimeMillis() - firstTokGpu) / 1000.0
                            gpuTps = ((tokCountGpu - 1) / dur).toFloat()
                            gpuTtft = firstTokGpu - startGpu
                        }
                        inferenceCoordinator.freeModel()
                    }

                    val rec = if (gpuTps != null && gpuTps!! > cpuTps * 1.05f) "GPU" else "CPU"
                    val summary = if (gpuTps != null && gpuTps!! > 0f) {
                        if (rec == "GPU") {
                            val ratio = gpuTps!! / maxOf(cpuTps, 0.1f)
                            String.format(Locale.US, "Vulkan GPU is %.1fx faster than CPU on your device.", ratio)
                        } else {
                            val ratio = cpuTps / maxOf(gpuTps!!, 0.1f)
                            String.format(Locale.US, "CPU with KleidiAI is %.1fx faster than GPU on this chipset.", ratio)
                        }
                    } else {
                        "GPU acceleration unavailable on this device; CPU with KleidiAI is optimal."
                    }

                    benchmarkResult = BenchmarkResult(
                        cpuTokPerSec = cpuTps,
                        cpuTtftMs = cpuTtft,
                        gpuTokPerSec = gpuTps,
                        gpuTtftMs = gpuTtft,
                        recommendedBackend = rec,
                        summary = summary
                    )
                    benchmarkStatus = "Benchmark completed!"
                } catch (e: Throwable) {
                    benchmarkStatus = "Benchmark error: ${e.message}"
                } finally {
                    try { activePfd?.close() } catch (_: Throwable) { }
                    activePfd = null
                    isBenchmarking = false
                    loadModelForSelectedLocked()
                }
            }
        }
    }

    fun applyBenchmarkRecommendation() {
        benchmarkResult?.let { res ->
            selectComputeBackend(res.recommendedBackend)
        }
    }

    fun refreshDeviceRamInfo() {
        ioScope.launch {
            val info = queryDeviceRamInfo()
            withContext(Dispatchers.Main) {
                deviceRamInfo = info
            }
        }
    }

    private fun queryDeviceRamInfo(): String {
        return try {
            val actManager = getApplication<Application>().getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            actManager.getMemoryInfo(memInfo)
            val availGb = String.format(Locale.US, "%.1f", memInfo.availMem / (1024.0 * 1024.0 * 1024.0))
            val totalGb = String.format(Locale.US, "%.1f", memInfo.totalMem / (1024.0 * 1024.0 * 1024.0))
            "$availGb GB free / $totalGb GB total"
        } catch (_: Throwable) {
            "Unknown"
        }
    }

    override fun onCleared() {
        inferenceCoordinator.requestStop()
        genJob?.cancel()
        directDownloadJob?.cancel()
        val pfdToClose = activePfd
        activePfd = null
        CoroutineScope(Dispatchers.IO).launch {
            try {
                inferenceCoordinator.freeModel()
                pfdToClose?.close()
            } catch (_: Throwable) { }
            ioScope.cancel()
        }
        super.onCleared()
    }
}
