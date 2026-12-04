package com.rabbitos3.launcher.ai

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.rabbitos3.launcher.data.AcceleratorMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors

data class LocalEngineStatus(
    val isLoaded: Boolean = false,
    val isLoading: Boolean = false,
    val isGenerating: Boolean = false,
    val loadedModelName: String? = null,
    val loadedModelPath: String? = null,
    val activeBackend: String = "CPU",
    val activeTierLabel: String = "",
    val loadTimeMs: Long = 0L,
    val error: String? = null
)

private data class BackendCandidate(
    val label: String,
    val createBackend: () -> Backend
)

/**
 * Thread-safe owner for Google LiteRT-LM on-device offline LLM execution.
 * Key features:
 * - Preserves the live `Conversation` & KV-cache across turns so follow-ups like
 *   "la opción 3 y la 4" stay 100% fluid, fast, and natural (only rolls over smoothly
 *   when switching models, clearing chat, or nearing the token limit).
 * - Adapts automatically to host hardware (NPU -> GPU OpenCL -> CPU XNNPack) via HardwareProfiler.
 * - Supports offline vision (`Content.ImageFile`) on multimodal Gemma 4 `.litertlm` models with
 *   safe text-only fallback.
 */
class LocalLiteRtEngine(private val context: Context) {

    val hardwareProfile: HardwareProfile = HardwareProfiler.inspect(context)

    private val executor = Executors.newSingleThreadExecutor()
    private val dispatcher = executor.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val mutex = Mutex()

    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private var loadedModelPath: String? = null
    private var loadedAccelMode: AcceleratorMode? = null
    private var loadedSupportsVision: Boolean = false

    private val _status = MutableStateFlow(LocalEngineStatus())
    val status: StateFlow<LocalEngineStatus> = _status.asStateFlow()

    val currentLoadedModelPath: String?
        get() = _status.value.loadedModelPath

    suspend fun ensureLoaded(
        modelPath: String,
        acceleratorMode: AcceleratorMode,
        stableSystemInstruction: String,
        supportsVision: Boolean = false,
        tierLabel: String = ""
    ): Result<Unit> = withContext(dispatcher) {
        mutex.withLock {
            val file = File(modelPath)
            if (modelPath.isBlank() || !file.exists() || file.length() < 1_000_000L) {
                return@withLock Result.failure(
                    IllegalStateException("Sin modelo .litertlm offline. Descarga uno en Ajustes → IA Offline.")
                )
            }

            // Keep the live Conversation & KV-cache warm across turns!
            // Only recreate if model/accelerator changed, conversation is null, or context window is near full.
            if (engine != null && loadedModelPath == modelPath && loadedAccelMode == acceleratorMode) {
                val conv = conversation
                val tokenCount = runCatching { conv?.getTokenCount() ?: 0 }.getOrDefault(0)
                if (conv == null || !conv.isAlive || tokenCount >= CONTEXT_ROLLOVER_TOKENS) {
                    recreateConversationLocked(stableSystemInstruction)
                }
                if (tierLabel.isNotBlank()) {
                    _status.update { it.copy(activeTierLabel = tierLabel) }
                }
                return@withLock Result.success(Unit)
            }

            releaseLocked()
            _status.value = LocalEngineStatus(
                isLoading = true,
                loadedModelName = file.name,
                activeTierLabel = tierLabel
            )

            val cacheDir = File(context.cacheDir, "litert_cache").apply { mkdirs() }.absolutePath
            val candidates = buildBackendCascade(acceleratorMode, file.name)
            val startMs = System.currentTimeMillis()

            var initializedEngine: Engine? = null
            var chosenLabel = "CPU"
            var visionReady = false
            var lastFailure: Throwable? = null

            for ((index, candidate) in candidates.withIndex()) {
                // If model supports vision, try initializing with visionBackend first, then fall back to text-only
                val attempt = if (supportsVision) {
                    runCatching {
                        val visionBackend = if (hardwareProfile.hasOpenClGpu) Backend.GPU() else Backend.CPU()
                        val cfg = EngineConfig(
                            modelPath = modelPath,
                            backend = candidate.createBackend(),
                            visionBackend = visionBackend,
                            maxNumTokens = MAX_NUM_TOKENS,
                            cacheDir = cacheDir
                        )
                        val candidateEngine = Engine(cfg)
                        candidateEngine.initialize()
                        candidateEngine to true
                    }.recoverCatching {
                        val cfg = EngineConfig(
                            modelPath = modelPath,
                            backend = candidate.createBackend(),
                            maxNumTokens = MAX_NUM_TOKENS,
                            cacheDir = cacheDir
                        )
                        val candidateEngine = Engine(cfg)
                        candidateEngine.initialize()
                        candidateEngine to false
                    }
                } else {
                    runCatching {
                        val cfg = EngineConfig(
                            modelPath = modelPath,
                            backend = candidate.createBackend(),
                            maxNumTokens = MAX_NUM_TOKENS,
                            cacheDir = cacheDir
                        )
                        val candidateEngine = Engine(cfg)
                        candidateEngine.initialize()
                        candidateEngine to false
                    }
                }

                if (attempt.isSuccess) {
                    val (eng, hasVis) = attempt.getOrNull()!!
                    initializedEngine = eng
                    visionReady = hasVis
                    chosenLabel = if (index == 0) candidate.label else "${candidate.label} (fallback)"
                    break
                } else {
                    lastFailure = attempt.exceptionOrNull()
                }
            }

            val readyEngine = initializedEngine
            if (readyEngine != null) {
                engine = readyEngine
                loadedModelPath = modelPath
                loadedAccelMode = acceleratorMode
                loadedSupportsVision = visionReady
                recreateConversationLocked(stableSystemInstruction)
                val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                _status.value = LocalEngineStatus(
                    isLoaded = true,
                    isLoading = false,
                    loadedModelName = file.name,
                    loadedModelPath = modelPath,
                    activeBackend = chosenLabel,
                    activeTierLabel = tierLabel,
                    loadTimeMs = elapsed
                )
                Result.success(Unit)
            } else {
                engine = null
                conversation = null
                loadedModelPath = null
                loadedAccelMode = null
                loadedSupportsVision = false
                val err = lastFailure ?: IllegalStateException("No se pudo inicializar el motor offline")
                _status.value = LocalEngineStatus(
                    isLoaded = false,
                    isLoading = false,
                    error = err.message ?: "Error al cargar el modelo offline"
                )
                Result.failure(err)
            }
        }
    }

    private fun buildBackendCascade(mode: AcceleratorMode, modelFileName: String): List<BackendCandidate> {
        val list = mutableListOf<BackendCandidate>()
        val npuDispatchDir = HardwareProfiler.prepareIsolatedNpuDispatchDir(context, hardwareProfile)
        val npuLabel = when (hardwareProfile.npuVendor) {
            NpuVendor.GOOGLE_TENSOR -> "NPU (Tensor)"
            NpuVendor.QUALCOMM_HTP -> "NPU (Hexagon)"
            NpuVendor.NONE -> "NPU"
        }
        val lowerName = modelFileName.lowercase()
        val looksNpuModel = lowerName.contains("npu") || lowerName.contains("tensor") || lowerName.contains("qualcomm")
        val looksGpuOnlyModel = lowerName.contains("-gpu.")

        when (mode) {
            AcceleratorMode.AUTO -> {
                if (npuDispatchDir != null && (looksNpuModel || !looksGpuOnlyModel)) {
                    list.add(BackendCandidate(npuLabel) { Backend.NPU(npuDispatchDir) })
                }
                if (hardwareProfile.hasOpenClGpu || looksGpuOnlyModel) {
                    list.add(BackendCandidate("GPU (OpenCL)") { Backend.GPU() })
                }
                list.add(BackendCandidate("CPU (${hardwareProfile.cpuCores} hilos)") { Backend.CPU() })
            }
            AcceleratorMode.NPU -> {
                if (npuDispatchDir != null) {
                    list.add(BackendCandidate(npuLabel) { Backend.NPU(npuDispatchDir) })
                }
                if (hardwareProfile.hasOpenClGpu) {
                    list.add(BackendCandidate("GPU (OpenCL)") { Backend.GPU() })
                }
                list.add(BackendCandidate("CPU") { Backend.CPU() })
            }
            AcceleratorMode.GPU -> {
                list.add(BackendCandidate("GPU (OpenCL)") { Backend.GPU() })
                list.add(BackendCandidate("CPU") { Backend.CPU() })
            }
            AcceleratorMode.CPU -> {
                list.add(BackendCandidate("CPU (${hardwareProfile.cpuCores} hilos)") { Backend.CPU() })
            }
        }
        return list
    }

    private fun recreateConversationLocked(systemInstruction: String) {
        val currentEngine = engine ?: return
        runCatching { conversation?.close() }
        conversation = null
        conversation = currentEngine.createConversation(
            ConversationConfig(
                systemInstruction = Contents.of(systemInstruction),
                samplerConfig = SamplerConfig(
                    topK = 36,
                    topP = 0.92,
                    temperature = 0.72
                )
            )
        )
    }

    suspend fun generateStreaming(
        modelPath: String,
        acceleratorMode: AcceleratorMode,
        stableSystemInstruction: String,
        turnPrompt: String,
        supportsVision: Boolean = false,
        tierLabel: String = "",
        imageFile: File? = null,
        onToken: (String) -> Unit
    ): Result<String> = withContext(dispatcher) {
        val loadRes = ensureLoaded(
            modelPath = modelPath,
            acceleratorMode = acceleratorMode,
            stableSystemInstruction = stableSystemInstruction,
            supportsVision = supportsVision,
            tierLabel = tierLabel
        )
        if (loadRes.isFailure) {
            return@withContext Result.failure(loadRes.exceptionOrNull()!!)
        }

        mutex.withLock {
            val conv = conversation
                ?: return@withLock Result.failure(IllegalStateException("Conversación offline no inicializada"))

            _status.update { it.copy(isGenerating = true, error = null) }
            val fullReply = StringBuilder()

            try {
                val flow = if (imageFile != null && imageFile.exists() && loadedSupportsVision) {
                    val contents = Contents.of(
                        Content.ImageFile(imageFile.absolutePath),
                        Content.Text(turnPrompt)
                    )
                    conv.sendMessageAsync(contents)
                } else {
                    conv.sendMessageAsync(turnPrompt)
                }

                flow.collect { chunk ->
                    val piece = chunk.toString()
                    if (piece.isNotEmpty()) {
                        fullReply.append(piece)
                        onToken(piece)
                    }
                }
                Result.success(fullReply.toString())
            } catch (e: CancellationException) {
                runCatching { conv.cancelProcess() }
                throw e
            } catch (e: Exception) {
                // If context overflowed unexpectedly, reset conversation cleanly so next turn recovers
                if (e.message?.contains("token", ignoreCase = true) == true ||
                    e.message?.contains("context", ignoreCase = true) == true
                ) {
                    runCatching { recreateConversationLocked(stableSystemInstruction) }
                }
                _status.update { it.copy(error = e.message) }
                Result.failure(e)
            } finally {
                _status.update { it.copy(isGenerating = false) }
            }
        }
    }

    fun cancelGeneration() {
        runCatching { conversation?.cancelProcess() }
    }

    suspend fun resetConversation(systemInstruction: String) = withContext(dispatcher) {
        mutex.withLock {
            if (engine != null) {
                recreateConversationLocked(systemInstruction)
            }
        }
    }

    suspend fun unload() = withContext(dispatcher) {
        mutex.withLock {
            releaseLocked()
        }
    }

    private suspend fun releaseLocked() {
        _status.update { it.copy(isLoaded = false, isLoading = false) }
        while (_status.value.isGenerating) {
            runCatching { conversation?.cancelProcess() }
            delay(100)
        }
        runCatching { conversation?.close() }
        conversation = null
        runCatching { engine?.close() }
        engine = null
        loadedModelPath = null
        loadedAccelMode = null
        loadedSupportsVision = false
        _status.value = LocalEngineStatus()
    }

    fun shutdown() {
        executor.execute {
            runCatching { conversation?.cancelProcess() }
            runCatching { conversation?.close() }
            conversation = null
            runCatching { engine?.close() }
            engine = null
            scope.cancel()
            executor.shutdown()
        }
    }

    private companion object {
        const val MAX_NUM_TOKENS = 4096
        const val CONTEXT_ROLLOVER_TOKENS = 3100
    }
}
