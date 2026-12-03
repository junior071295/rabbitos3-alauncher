package com.rabbitos3.launcher.ai

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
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
    val activeBackend: String = "CPU",
    val error: String? = null
)

/**
 * Thread-safe owner for Google LiteRT-LM on-device offline LLM execution.
 * Follows LiteRT-LM lifecycle mandates:
 * - Single dedicated background executor for initialize, sendMessageAsync, cancelProcess, and close
 * - Close Conversation before Engine, each exactly once
 * - Automatic GPU -> CPU fallback for maximum Pixel 4a / LineageOS stability
 */
class LocalLiteRtEngine(private val context: Context) {

    private val executor = Executors.newSingleThreadExecutor()
    private val dispatcher = executor.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val mutex = Mutex()

    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private var loadedModelPath: String? = null
    private var loadedWithGpu: Boolean = false
    private var lastSystemInstruction: String = ""

    private val _status = MutableStateFlow(LocalEngineStatus())
    val status: StateFlow<LocalEngineStatus> = _status.asStateFlow()

    suspend fun ensureLoaded(
        modelPath: String,
        useGpu: Boolean,
        systemInstruction: String
    ): Result<Unit> = withContext(dispatcher) {
        mutex.withLock {
            val file = File(modelPath)
            if (modelPath.isBlank() || !file.exists() || file.length() < 1_000_000L) {
                return@withLock Result.failure(
                    IllegalStateException("No offline .litertlm model found. Download one in Settings -> Offline AI.")
                )
            }

            if (engine != null && loadedModelPath == modelPath && loadedWithGpu == useGpu) {
                // If system instruction changed significantly (e.g. new memories), refresh conversation
                if (conversation == null || lastSystemInstruction != systemInstruction) {
                    recreateConversationLocked(systemInstruction)
                }
                return@withLock Result.success(Unit)
            }

            releaseLocked()
            _status.value = LocalEngineStatus(isLoading = true, loadedModelName = file.name)

            val preferredBackend = if (useGpu) Backend.GPU() else Backend.CPU()
            val cacheDir = File(context.cacheDir, "litert_cache").apply { mkdirs() }.absolutePath

            val initResult = runCatching {
                val cfg = EngineConfig(
                    modelPath = modelPath,
                    backend = preferredBackend,
                    cacheDir = cacheDir
                )
                val newEngine = Engine(cfg)
                newEngine.initialize()
                newEngine to if (useGpu) "GPU" else "CPU"
            }.recoverCatching { gpuError ->
                if (!useGpu) throw gpuError
                // Automatic safe fallback to CPU if Pixel 4a / LineageOS lacks OpenCL support
                val cpuCfg = EngineConfig(
                    modelPath = modelPath,
                    backend = Backend.CPU(),
                    cacheDir = cacheDir
                )
                val cpuEngine = Engine(cpuCfg)
                cpuEngine.initialize()
                cpuEngine to "CPU (fallback)"
            }

            initResult.fold(
                onSuccess = { (readyEngine, backendLabel) ->
                    engine = readyEngine
                    loadedModelPath = modelPath
                    loadedWithGpu = useGpu
                    recreateConversationLocked(systemInstruction)
                    _status.value = LocalEngineStatus(
                        isLoaded = true,
                        isLoading = false,
                        loadedModelName = file.name,
                        activeBackend = backendLabel
                    )
                    Result.success(Unit)
                },
                onFailure = { err ->
                    engine = null
                    conversation = null
                    loadedModelPath = null
                    _status.value = LocalEngineStatus(
                        isLoaded = false,
                        isLoading = false,
                        error = err.message ?: "Failed to load offline model"
                    )
                    Result.failure(err)
                }
            )
        }
    }

    private fun recreateConversationLocked(systemInstruction: String) {
        val currentEngine = engine ?: return
        runCatching { conversation?.close() }
        conversation = null
        conversation = currentEngine.createConversation(
            ConversationConfig(
                systemInstruction = Contents.of(systemInstruction),
                samplerConfig = SamplerConfig(
                    topK = 32,
                    topP = 0.92,
                    temperature = 0.7
                )
            )
        )
        lastSystemInstruction = systemInstruction
    }

    suspend fun generateStreaming(
        modelPath: String,
        useGpu: Boolean,
        systemInstruction: String,
        prompt: String,
        onToken: (String) -> Unit
    ): Result<String> = withContext(dispatcher) {
        val loadRes = ensureLoaded(modelPath, useGpu, systemInstruction)
        if (loadRes.isFailure) {
            return@withContext Result.failure(loadRes.exceptionOrNull()!!)
        }

        mutex.withLock {
            val conv = conversation
                ?: return@withLock Result.failure(IllegalStateException("Offline conversation not initialized"))

            _status.update { it.copy(isGenerating = true, error = null) }
            val fullReply = StringBuilder()

            try {
                conv.sendMessageAsync(prompt).collect { chunk ->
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
        lastSystemInstruction = ""
        _status.value = LocalEngineStatus()
    }

    fun shutdown() {
        scope.launchSafeShutdown()
    }

    private fun CoroutineScope.launchSafeShutdown() {
        val job = kotlinx.coroutines.GlobalScope
        // Run cleanup on the owning single-thread executor before shutting it down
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
}
