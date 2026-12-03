package com.rabbitos3.launcher.ai

import com.rabbitos3.launcher.data.AiRoutingMode
import com.rabbitos3.launcher.data.ChatMessage
import com.rabbitos3.launcher.data.LauncherPrefs
import com.rabbitos3.launcher.data.LocalMemoryDb
import com.rabbitos3.launcher.data.MemoryItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class AssistantUiState(
    val messages: List<ChatMessage> = emptyList(),
    val memories: List<MemoryItem> = emptyList(),
    val geminiContext: String = "",
    val isThinking: Boolean = false,
    val streamingReply: String = "",
    val streamingEngine: String = "gemini", // "gemini" | "local"
    val errorBanner: String? = null
)

class AssistantCoordinator(
    private val memoryDb: LocalMemoryDb,
    private val prefs: LauncherPrefs,
    private val geminiClient: GeminiInteractionsClient,
    val localEngine: LocalLiteRtEngine,
    private val voiceController: VoiceController
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(AssistantUiState())
    val state: StateFlow<AssistantUiState> = _state.asStateFlow()

    private var activeGenerationJob: Job? = null

    init {
        refreshFromDb()
    }

    fun refreshFromDb() {
        scope.launch(Dispatchers.IO) {
            val msgs = memoryDb.getRecentMessages(limit = 100)
            val mems = memoryDb.getAllMemories()
            val ctx = memoryDb.getGeminiContextProfile()
            _state.update {
                it.copy(
                    messages = msgs,
                    memories = mems,
                    geminiContext = ctx
                )
            }
        }
    }

    fun updateGeminiContext(text: String) {
        scope.launch(Dispatchers.IO) {
            memoryDb.setGeminiContextProfile(text)
            val updated = memoryDb.getGeminiContextProfile()
            _state.update { it.copy(geminiContext = updated) }
            // Reset cloud interaction & local conversation so updated Gemini context takes effect immediately
            prefs.update { it.copy(lastGeminiInteractionId = null, pendingOfflineSync = true) }
            localEngine.resetConversation(
                memoryDb.buildUnifiedSystemPrompt("", isLocalOffline = true, includeRecentTranscript = true)
            )
        }
    }

    fun addManualMemory(fact: String, category: String = "general") {
        scope.launch(Dispatchers.IO) {
            if (memoryDb.addMemory(fact, category, "manual") > 0L) {
                val mems = memoryDb.getAllMemories()
                _state.update { it.copy(memories = mems) }
                localEngine.resetConversation(
                    memoryDb.buildUnifiedSystemPrompt("", isLocalOffline = true, includeRecentTranscript = true)
                )
            }
        }
    }

    fun deleteMemory(id: Long) {
        scope.launch(Dispatchers.IO) {
            memoryDb.deleteMemory(id)
            val mems = memoryDb.getAllMemories()
            _state.update { it.copy(memories = mems) }
        }
    }

    fun exportMemoryJson(): String = memoryDb.exportBackupJson()

    fun importMemoryOrGeminiInfo(raw: String, onDone: (Int) -> Unit) {
        scope.launch(Dispatchers.IO) {
            val count = memoryDb.importBackupOrText(raw)
            val mems = memoryDb.getAllMemories()
            val ctx = memoryDb.getGeminiContextProfile()
            _state.update { it.copy(memories = mems, geminiContext = ctx) }
            prefs.update { it.copy(lastGeminiInteractionId = null, pendingOfflineSync = true) }
            withContext(Dispatchers.Main) { onDone(count) }
        }
    }

    fun clearConversationHistory() {
        cancelGeneration()
        scope.launch(Dispatchers.IO) {
            memoryDb.clearMessages()
            prefs.update { it.copy(lastGeminiInteractionId = null, pendingOfflineSync = false) }
            localEngine.resetConversation(
                memoryDb.buildUnifiedSystemPrompt("", isLocalOffline = true, includeRecentTranscript = false)
            )
            _state.update { it.copy(messages = emptyList(), streamingReply = "", errorBanner = null) }
        }
    }

    fun dismissError() {
        _state.update { it.copy(errorBanner = null) }
    }

    fun cancelGeneration() {
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        localEngine.cancelGeneration()
        voiceController.stopSpeaking()
        _state.update { it.copy(isThinking = false, streamingReply = "") }
    }

    fun sendUserMessage(
        rawText: String,
        hasInternet: Boolean,
        imageFile: File? = null
    ) {
        val text = rawText.trim()
        if (text.isBlank() && imageFile == null) return
        if (_state.value.isThinking) return

        voiceController.stopSpeaking()

        activeGenerationJob = scope.launch {
            val config = prefs.config.value
            val explicitSaved = mutableListOf<String>()

            // 1. Always detect & save explicit memory phrases locally (works 100% offline too)
            val explicitFact = extractExplicitMemoryCommand(text)
            if (explicitFact != null) {
                withContext(Dispatchers.IO) {
                    if (memoryDb.addMemory(explicitFact, category = "general", source = "local") > 0L) {
                        explicitSaved.add(explicitFact)
                    }
                }
            }

            // 2. Store user message locally
            val userMsg = ChatMessage(
                role = "user",
                content = text.ifBlank { "[photo]" },
                engine = "user",
                imagePath = imageFile?.absolutePath
            )
            withContext(Dispatchers.IO) { memoryDb.addMessage(userMsg) }
            refreshFromDb()

            // 3. Determine execution engine: Gemini Cloud vs Local LiteRT-LM Offline
            val hasApiKey = config.geminiApiKey.isNotBlank()
            val hasLocalModel = config.localModelPath.isNotBlank() && File(config.localModelPath).exists()

            val useCloud: Boolean = when (config.routingMode) {
                AiRoutingMode.CLOUD_ONLY -> true
                AiRoutingMode.LOCAL_ONLY -> false
                AiRoutingMode.AUTO -> when {
                    hasInternet && hasApiKey -> true
                    imageFile != null && hasInternet && hasApiKey -> true
                    hasLocalModel -> false
                    hasInternet && hasApiKey -> true
                    else -> false
                }
            }

            if (useCloud) {
                if (!hasInternet) {
                    handleUnavailable(
                        "No internet connection. Switch to AUTO or OFFLINE mode in Settings to chat locally.",
                        explicitSaved
                    )
                    return@launch
                }
                if (!hasApiKey) {
                    handleUnavailable(
                        "Add your Gemini API key in Settings -> Gemini Cloud (or download an offline model for local chat).",
                        explicitSaved
                    )
                    return@launch
                }
                runGeminiCloud(
                    text = text,
                    imageFile = imageFile,
                    explicitSavedMemories = explicitSaved
                )
            } else {
                if (!hasLocalModel) {
                    val hint = if (explicitSaved.isNotEmpty()) {
                        "Guardado en memoria local: \"${explicitSaved.first()}\". " +
                            "Para conversar 100% offline, descarga un modelo local (Qwen3 0.6B ~600 MB) en Settings -> Offline AI."
                    } else if (!hasInternet) {
                        "Sin conexión y sin modelo offline descargado todavía. Conéctate a Wi-Fi y descarga Qwen3 0.6B (~600 MB) en Settings -> Offline AI."
                    } else {
                        "Configura tu Gemini API key en Settings -> Gemini Cloud, o descarga un modelo local en Settings -> Offline AI."
                    }
                    saveAssistantReply(hint, engine = "system", savedMemories = explicitSaved)
                    return@launch
                }
                runLocalOffline(
                    text = text,
                    hadImage = imageFile != null,
                    explicitSavedMemories = explicitSaved
                )
            }
        }
    }

    private suspend fun runGeminiCloud(
        text: String,
        imageFile: File?,
        explicitSavedMemories: List<String>
    ) {
        val config = prefs.config.value
        val needsTranscriptSync = config.pendingOfflineSync || config.lastGeminiInteractionId == null
        val prevId = if (config.pendingOfflineSync) null else config.lastGeminiInteractionId

        val systemPrompt = withContext(Dispatchers.IO) {
            memoryDb.buildUnifiedSystemPrompt(
                userQuery = text,
                isLocalOffline = false,
                includeRecentTranscript = needsTranscriptSync
            )
        }

        _state.update {
            it.copy(
                isThinking = true,
                streamingReply = "",
                streamingEngine = "gemini",
                errorBanner = null
            )
        }

        var attemptPrevId = prevId
        var retriedWithoutPrevId = false

        while (true) {
            val rawBuilder = StringBuilder()
            var capturedId: String? = null
            var retryNeeded = false
            var fatalError: String? = null

            geminiClient.streamInteraction(
                apiKey = config.geminiApiKey,
                model = config.geminiModel,
                userText = text,
                systemInstruction = systemPrompt,
                previousInteractionId = attemptPrevId,
                imageFile = imageFile,
                enableGoogleSearch = config.enableGoogleSearch
            ).collect { event ->
                when (event) {
                    is GeminiStreamEvent.InteractionCreated -> {
                        capturedId = event.interactionId
                    }
                    is GeminiStreamEvent.TextDelta -> {
                        rawBuilder.append(event.text)
                        _state.update { it.copy(streamingReply = stripMemoryTags(rawBuilder.toString())) }
                    }
                    is GeminiStreamEvent.Completed -> {
                        if (!event.interactionId.isNullOrBlank()) capturedId = event.interactionId
                    }
                    is GeminiStreamEvent.Error -> {
                        if (event.isInvalidPreviousId && !retriedWithoutPrevId) {
                            retryNeeded = true
                        } else {
                            fatalError = event.message
                        }
                    }
                }
            }

            if (retryNeeded) {
                retriedWithoutPrevId = true
                attemptPrevId = null
                prefs.update { it.copy(lastGeminiInteractionId = null) }
                _state.update { it.copy(streamingReply = "") }
                continue
            }

            if (fatalError != null) {
                _state.update { it.copy(isThinking = false, streamingReply = "", errorBanner = fatalError) }
                return
            }

            val rawReply = rawBuilder.toString().trim()
            val extractedMemories = extractMemoryTags(rawReply)
            val allSaved = (explicitSavedMemories + extractedMemories).distinct()
            val cleanReply = stripMemoryTags(rawReply).ifBlank { "(empty response)" }

            withContext(Dispatchers.IO) {
                extractedMemories.forEach { fact ->
                    memoryDb.addMemory(fact, category = "general", source = "gemini")
                }
            }

            prefs.update {
                it.copy(
                    lastGeminiInteractionId = capturedId ?: it.lastGeminiInteractionId,
                    pendingOfflineSync = false
                )
            }

            saveAssistantReply(cleanReply, engine = "gemini", savedMemories = allSaved)
            return
        }
    }

    private suspend fun runLocalOffline(
        text: String,
        hadImage: Boolean,
        explicitSavedMemories: List<String>
    ) {
        val config = prefs.config.value
        val systemPrompt = withContext(Dispatchers.IO) {
            memoryDb.buildUnifiedSystemPrompt(
                userQuery = text,
                isLocalOffline = true,
                includeRecentTranscript = true
            )
        }

        _state.update {
            it.copy(
                isThinking = true,
                streamingReply = "",
                streamingEngine = "local",
                errorBanner = null
            )
        }

        val effectivePrompt = if (hadImage) {
            "$text\n(Note: User attached an image, but you are running in text-only offline mode.)"
        } else {
            text
        }

        val buffer = StringBuilder()
        val result = try {
            localEngine.generateStreaming(
                modelPath = config.localModelPath,
                useGpu = config.localUseGpu,
                systemInstruction = systemPrompt,
                prompt = effectivePrompt,
                onToken = { piece ->
                    buffer.append(piece)
                    val visible = cleanThinkingTags(buffer.toString())
                    _state.update { it.copy(streamingReply = visible) }
                }
            )
        } catch (e: CancellationException) {
            throw e
        }

        result.fold(
            onSuccess = { full ->
                val cleaned = cleanThinkingTags(full).ifBlank { "(empty response)" }
                // Mark pending sync so next Gemini online turn absorbs offline conversation continuity
                prefs.update { it.copy(pendingOfflineSync = true) }
                saveAssistantReply(cleaned, engine = "local", savedMemories = explicitSavedMemories)
            },
            onFailure = { err ->
                _state.update {
                    it.copy(
                        isThinking = false,
                        streamingReply = "",
                        errorBanner = err.message ?: "Offline model error"
                    )
                }
            }
        )
    }

    private suspend fun handleUnavailable(message: String, savedMemories: List<String>) {
        saveAssistantReply(message, engine = "system", savedMemories = savedMemories)
    }

    private suspend fun saveAssistantReply(
        reply: String,
        engine: String,
        savedMemories: List<String>
    ) {
        val msg = ChatMessage(
            role = "assistant",
            content = reply,
            engine = engine,
            savedMemories = savedMemories
        )
        withContext(Dispatchers.IO) { memoryDb.addMessage(msg) }
        _state.update {
            it.copy(
                isThinking = false,
                streamingReply = ""
            )
        }
        refreshFromDb()

        val cfg = prefs.config.value
        if (cfg.autoSpeakReplies && engine != "system") {
            voiceController.speak(reply, cfg.voiceLanguage)
        }
    }

    private fun extractMemoryTags(raw: String): List<String> =
        MEMORY_TAG_REGEX.findAll(raw)
            .map { it.groupValues[1].trim() }
            .filter { it.length >= 3 }
            .toList()

    private fun stripMemoryTags(raw: String): String =
        MEMORY_TAG_REGEX.replace(raw, "").trim()

    private fun cleanThinkingTags(raw: String): String {
        // Strip Qwen3 <think>...</think> reasoning blocks cleanly for voice/card output
        val noClosedThink = raw.replace(Regex("<think>[\\s\\S]*?</think>", RegexOption.IGNORE_CASE), "")
        val openIdx = noClosedThink.indexOf("<think>", ignoreCase = true)
        return if (openIdx >= 0) noClosedThink.substring(0, openIdx).trim() else noClosedThink.trim()
    }

    private fun extractExplicitMemoryCommand(text: String): String? {
        val patterns = listOf(
            Regex("^(?:recuerda|acuérdate|acuerdate|anota|guarda(?:\\s+en\\s+memoria)?)\\s+que\\s+(.+)", RegexOption.IGNORE_CASE),
            Regex("^(?:remember|note|save)\\s+that\\s+(.+)", RegexOption.IGNORE_CASE),
            Regex("^/remember\\s+(.+)", RegexOption.IGNORE_CASE)
        )
        for (p in patterns) {
            val match = p.find(text.trim())
            if (match != null) {
                val fact = match.groupValues[1].trim().trimEnd('.')
                if (fact.length >= 3) return fact
            }
        }
        return null
    }

    private companion object {
        val MEMORY_TAG_REGEX = Regex("\\[MEMORY:\\s*([^\\]]+)\\]", RegexOption.IGNORE_CASE)
    }
}
