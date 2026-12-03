package com.rabbitos3.launcher.ai

import com.rabbitos3.launcher.data.AiRoutingMode
import com.rabbitos3.launcher.data.ChatMessage
import com.rabbitos3.launcher.data.KnowledgeItem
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
    val knowledge: List<KnowledgeItem> = emptyList(),
    val geminiContext: String = "",
    val isThinking: Boolean = false,
    val isDistillingKnowledge: Boolean = false,
    val streamingReply: String = "",
    val streamingEngine: String = "gemini",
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
            val knows = memoryDb.getAllKnowledge()
            val ctx = memoryDb.getGeminiContextProfile()
            _state.update {
                it.copy(
                    messages = msgs,
                    memories = mems,
                    knowledge = knows,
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
            _state.update { it.copy(memories = memoryDb.getAllMemories()) }
        }
    }

    fun addManualKnowledge(topic: String, summary: String) {
        scope.launch(Dispatchers.IO) {
            if (memoryDb.addKnowledge(topic, summary, "manual") > 0L) {
                _state.update { it.copy(knowledge = memoryDb.getAllKnowledge()) }
            }
        }
    }

    fun deleteKnowledge(id: Long) {
        scope.launch(Dispatchers.IO) {
            memoryDb.deleteKnowledge(id)
            _state.update { it.copy(knowledge = memoryDb.getAllKnowledge()) }
        }
    }

    /**
     * Online-to-Offline Knowledge Distillation:
     * While connected to Wi-Fi, asks Gemini (with Google Search grounding) to compile compact,
     * up-to-date general knowledge cards on chosen topics and saves them into Justin's local
     * SQLite knowledge base so LiteRT-LM Offline can use them without internet!
     */
    fun studyTopicsForOffline(topics: String, hasInternet: Boolean, onDone: (Int, String?) -> Unit) {
        val cfg = prefs.config.value
        if (!hasInternet) {
            onDone(0, "Conéctate a Wi-Fi para que Justin aprenda conocimiento nuevo.")
            return
        }
        if (cfg.geminiApiKey.isBlank()) {
            onDone(0, "Configura tu Gemini API key en Ajustes primero.")
            return
        }
        if (_state.value.isDistillingKnowledge) return

        val topicList = topics.trim().ifBlank { cfg.studyTopics }
        prefs.update { it.copy(studyTopics = topicList) }

        scope.launch {
            _state.update { it.copy(isDistillingKnowledge = true, errorBanner = null) }
            val prompt = buildString {
                appendLine("Generate 8 concise, high-density, up-to-date general knowledge facts/summaries in Spanish covering these topics:")
                appendLine(topicList)
                appendLine()
                appendLine("Output ONLY lines in this exact format (no extra commentary):")
                appendLine("[KNOWLEDGE: short topic | concise factual summary under 180 characters]")
            }

            val raw = StringBuilder()
            var apiError: String? = null

            geminiClient.streamInteraction(
                apiKey = cfg.geminiApiKey,
                model = cfg.geminiModel,
                userText = prompt,
                systemInstruction = "You distill compact, accurate, up-to-date general knowledge cards for an offline on-device assistant.",
                previousInteractionId = null,
                imageFile = null,
                enableGoogleSearch = cfg.enableGoogleSearch
            ).collect { event ->
                when (event) {
                    is GeminiStreamEvent.TextDelta -> raw.append(event.text)
                    is GeminiStreamEvent.Error -> apiError = event.message
                    else -> Unit
                }
            }

            if (apiError != null) {
                _state.update { it.copy(isDistillingKnowledge = false) }
                onDone(0, apiError)
                return@launch
            }

            val items = extractKnowledgeTags(raw.toString())
            var savedCount = 0
            withContext(Dispatchers.IO) {
                items.forEach { (topic, summary) ->
                    if (memoryDb.addKnowledge(topic, summary, source = "wifi_study") > 0L) {
                        savedCount++
                    }
                }
            }

            refreshFromDb()
            _state.update { it.copy(isDistillingKnowledge = false) }
            onDone(savedCount, null)
        }
    }

    fun exportMemoryJson(): String = memoryDb.exportBackupJson()

    fun importMemoryOrGeminiInfo(raw: String, onDone: (Int) -> Unit) {
        scope.launch(Dispatchers.IO) {
            val count = memoryDb.importBackupOrText(raw)
            _state.update {
                it.copy(
                    memories = memoryDb.getAllMemories(),
                    knowledge = memoryDb.getAllKnowledge(),
                    geminiContext = memoryDb.getGeminiContextProfile()
                )
            }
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

            val explicitFact = extractExplicitMemoryCommand(text)
            if (explicitFact != null) {
                withContext(Dispatchers.IO) {
                    if (memoryDb.addMemory(explicitFact, category = "general", source = "local") > 0L) {
                        explicitSaved.add(explicitFact)
                    }
                }
            }

            val userMsg = ChatMessage(
                role = "user",
                content = text.ifBlank { "[foto]" },
                engine = "user",
                imagePath = imageFile?.absolutePath
            )
            withContext(Dispatchers.IO) { memoryDb.addMessage(userMsg) }
            refreshFromDb()

            val hasApiKey = config.geminiApiKey.isNotBlank()
            val hasLocalModel = config.localModelPath.isNotBlank() && File(config.localModelPath).exists()

            val useCloud: Boolean = when (config.routingMode) {
                AiRoutingMode.CLOUD_ONLY -> true
                AiRoutingMode.LOCAL_ONLY -> false
                AiRoutingMode.AUTO -> when {
                    hasInternet && hasApiKey -> true
                    hasLocalModel -> false
                    else -> false
                }
            }

            if (useCloud) {
                if (!hasInternet) {
                    saveAssistantReply(
                        "Sin conexión. Cambia a modo AUTO u OFFLINE para platicar localmente con Justin.",
                        engine = "system",
                        savedMemories = explicitSaved
                    )
                    return@launch
                }
                if (!hasApiKey) {
                    saveAssistantReply(
                        "Agrega tu Gemini API key en Ajustes → Gemini Cloud (o descarga un modelo local para conversar offline).",
                        engine = "system",
                        savedMemories = explicitSaved
                    )
                    return@launch
                }
                runGeminiCloud(text, imageFile, explicitSaved)
            } else {
                if (!hasLocalModel) {
                    val hint = if (explicitSaved.isNotEmpty()) {
                        "Guardado en memoria local: \"${explicitSaved.first()}\". " +
                            "Para conversar offline, descarga Qwen3 0.6B (~600 MB) en Ajustes → IA Offline."
                    } else if (!hasInternet) {
                        "Sin internet y sin modelo offline todavía. Conéctate a Wi-Fi y descarga Qwen3 0.6B (~600 MB) en Ajustes → IA Offline."
                    } else {
                        "Agrega tu Gemini API key en Ajustes → Gemini Cloud, o descarga un modelo local en Ajustes → IA Offline."
                    }
                    saveAssistantReply(hint, engine = "system", savedMemories = explicitSaved)
                    return@launch
                }
                runLocalOffline(text, hadImage = imageFile != null, explicitSavedMemories = explicitSaved)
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
                includeRecentTranscript = needsTranscriptSync,
                enableAutoLearnKnowledge = config.autoLearnOfflineKnowledge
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
                    is GeminiStreamEvent.InteractionCreated -> capturedId = event.interactionId
                    is GeminiStreamEvent.TextDelta -> {
                        rawBuilder.append(event.text)
                        _state.update { it.copy(streamingReply = stripAllMetaTags(rawBuilder.toString())) }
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
            val extractedKnowledge = if (config.autoLearnOfflineKnowledge) {
                extractKnowledgeTags(rawReply)
            } else {
                emptyList()
            }

            val allSavedMemories = (explicitSavedMemories + extractedMemories).distinct()
            val savedKnowledgeLabels = mutableListOf<String>()

            withContext(Dispatchers.IO) {
                extractedMemories.forEach { fact ->
                    memoryDb.addMemory(fact, category = "general", source = "gemini")
                }
                extractedKnowledge.forEach { (topic, summary) ->
                    if (memoryDb.addKnowledge(topic, summary, source = "gemini_auto") > 0L) {
                        savedKnowledgeLabels.add("$topic: $summary")
                    }
                }
            }

            val cleanReply = stripAllMetaTags(rawReply).ifBlank { "(sin respuesta)" }

            prefs.update {
                it.copy(
                    lastGeminiInteractionId = capturedId ?: it.lastGeminiInteractionId,
                    pendingOfflineSync = false
                )
            }

            saveAssistantReply(
                reply = cleanReply,
                engine = "gemini",
                savedMemories = allSavedMemories,
                learnedKnowledge = savedKnowledgeLabels
            )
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
            "$text\n(Nota: el usuario adjuntó una foto, pero estás en modo offline solo texto.)"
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
                    _state.update { it.copy(streamingReply = cleanThinkingTags(buffer.toString())) }
                }
            )
        } catch (e: CancellationException) {
            throw e
        }

        result.fold(
            onSuccess = { full ->
                val cleaned = cleanThinkingTags(full).ifBlank { "(sin respuesta)" }
                prefs.update { it.copy(pendingOfflineSync = true) }
                saveAssistantReply(cleaned, engine = "local", savedMemories = explicitSavedMemories)
            },
            onFailure = { err ->
                _state.update {
                    it.copy(
                        isThinking = false,
                        streamingReply = "",
                        errorBanner = err.message ?: "Error del motor offline"
                    )
                }
            }
        )
    }

    private suspend fun saveAssistantReply(
        reply: String,
        engine: String,
        savedMemories: List<String> = emptyList(),
        learnedKnowledge: List<String> = emptyList()
    ) {
        val msg = ChatMessage(
            role = "assistant",
            content = reply,
            engine = engine,
            savedMemories = savedMemories,
            learnedKnowledge = learnedKnowledge
        )
        withContext(Dispatchers.IO) { memoryDb.addMessage(msg) }
        _state.update { it.copy(isThinking = false, streamingReply = "") }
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

    private fun extractKnowledgeTags(raw: String): List<Pair<String, String>> =
        KNOWLEDGE_TAG_REGEX.findAll(raw)
            .mapNotNull { match ->
                val body = match.groupValues[1].trim()
                val parts = body.split("|", limit = 2)
                if (parts.size == 2) {
                    val topic = parts[0].trim().ifBlank { "general" }
                    val summary = parts[1].trim()
                    if (summary.length >= 6) topic to summary else null
                } else if (body.length >= 6) {
                    "general" to body
                } else null
            }
            .toList()

    private fun stripAllMetaTags(raw: String): String =
        KNOWLEDGE_TAG_REGEX.replace(MEMORY_TAG_REGEX.replace(raw, ""), "").trim()

    private fun cleanThinkingTags(raw: String): String {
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
        val KNOWLEDGE_TAG_REGEX = Regex("\\[KNOWLEDGE:\\s*([^\\]]+)\\]", RegexOption.IGNORE_CASE)
    }
}
