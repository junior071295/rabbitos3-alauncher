package com.rabbitos3.launcher.ai

import android.content.Context
import com.rabbitos3.launcher.data.AiRoutingMode
import com.rabbitos3.launcher.data.ChatMessage
import com.rabbitos3.launcher.data.KnowledgeItem
import com.rabbitos3.launcher.data.LauncherPrefs
import com.rabbitos3.launcher.data.LocalMemoryDb
import com.rabbitos3.launcher.data.MemoryItem
import com.rabbitos3.launcher.data.ThoughtItem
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
    val thoughts: List<ThoughtItem> = emptyList(),
    val anticipatedTopics: List<String> = emptyList(),
    val activeContext: String = "",
    val geminiContext: String = "",
    val livingPortrait: String = "",
    val dailyAdvice: String = "",
    val isThinking: Boolean = false,
    val isDistillingKnowledge: Boolean = false,
    val activeSearchQueries: List<String> = emptyList(),
    val activeRoutingHint: String = "",
    val streamingReply: String = "",
    val streamingEngine: String = "gemini",
    val errorBanner: String? = null
)

class AssistantCoordinator(
    private val appContext: Context,
    private val memoryDb: LocalMemoryDb,
    private val prefs: LauncherPrefs,
    private val geminiClient: GeminiInteractionsClient,
    val localEngine: LocalLiteRtEngine,
    private val modelDownloadManager: ModelDownloadManager,
    private val voiceController: VoiceController,
    private val freeWebResearcher: FreeWebResearcher = FreeWebResearcher()
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val learningEngine = BackgroundLearningEngine(memoryDb, prefs, geminiClient, freeWebResearcher)

    private val _state = MutableStateFlow(AssistantUiState())
    val state: StateFlow<AssistantUiState> = _state.asStateFlow()

    private var activeGenerationJob: Job? = null

    init {
        refreshFromDb()
    }

    fun refreshFromDb() {
        scope.launch(Dispatchers.IO) {
            val msgs = memoryDb.getRecentMessages(limit = 120)
            val mems = memoryDb.getAllMemories()
            val knows = memoryDb.getAllKnowledge()
            val thoughts = memoryDb.getAllThoughts()
            val topics = memoryDb.getAnticipatedTopics()
            val activeCtx = memoryDb.getActiveContext()
            val ctx = memoryDb.getGeminiContextProfile()
            val portrait = memoryDb.getLivingPortrait()
            val advice = memoryDb.getDailyAdvice()
            _state.update {
                it.copy(
                    messages = msgs,
                    memories = mems,
                    knowledge = knows,
                    thoughts = thoughts,
                    anticipatedTopics = topics,
                    activeContext = activeCtx,
                    geminiContext = ctx,
                    livingPortrait = portrait,
                    dailyAdvice = advice
                )
            }
        }
    }

    fun clearActiveContext() {
        scope.launch(Dispatchers.IO) {
            memoryDb.clearActiveContext()
            prefs.update { it.copy(lastGeminiInteractionId = null) }
            refreshFromDb()
            localEngine.resetConversation(memoryDb.buildStableOfflineSystemPrompt())
        }
    }

    fun updateGeminiContext(text: String) {
        scope.launch(Dispatchers.IO) {
            memoryDb.setGeminiContextProfile(text)
            refreshFromDb()
            prefs.update { it.copy(lastGeminiInteractionId = null, pendingOfflineSync = true) }
            localEngine.resetConversation(memoryDb.buildStableOfflineSystemPrompt())
        }
    }

    fun addManualMemory(fact: String, category: String = "general") {
        scope.launch(Dispatchers.IO) {
            if (memoryDb.addMemory(fact, category, "manual") > 0L) {
                refreshFromDb()
                localEngine.resetConversation(memoryDb.buildStableOfflineSystemPrompt())
            }
        }
    }

    fun deleteMemory(id: Long) {
        scope.launch(Dispatchers.IO) {
            memoryDb.deleteMemory(id)
            refreshFromDb()
        }
    }

    fun addManualThought(type: String, content: String) {
        scope.launch(Dispatchers.IO) {
            if (memoryDb.addThought(type, content, "manual") > 0L) {
                refreshFromDb()
            }
        }
    }

    fun toggleThoughtDone(id: Long, done: Boolean) {
        scope.launch(Dispatchers.IO) {
            memoryDb.toggleThoughtDone(id, done)
            refreshFromDb()
        }
    }

    fun deleteThought(id: Long) {
        scope.launch(Dispatchers.IO) {
            memoryDb.deleteThought(id)
            refreshFromDb()
        }
    }

    fun deleteKnowledge(id: Long) {
        scope.launch(Dispatchers.IO) {
            memoryDb.deleteKnowledge(id)
            refreshFromDb()
        }
    }

    fun studyTopicsForOffline(topics: String, hasInternet: Boolean, onDone: (Int, String?) -> Unit) {
        if (!hasInternet) {
            onDone(0, "Conéctate a Wi-Fi para investigar en la web.")
            return
        }
        val cleaned = topics.trim()
        if (cleaned.isNotBlank()) {
            prefs.update { it.copy(studyTopics = cleaned) }
        }
        scope.launch {
            _state.update { it.copy(isDistillingKnowledge = true) }
            val res = learningEngine.runProactiveWebResearch(cleaned.ifBlank { null }) {
                refreshFromDb()
            }
            _state.update { it.copy(isDistillingKnowledge = false) }
            res.fold(
                onSuccess = { count -> onDone(count, null) },
                onFailure = { err -> onDone(0, err.message) }
            )
        }
    }

    fun runSilentIdleResearchIfDue(hasInternet: Boolean) {
        val cfg = prefs.config.value
        if (!hasInternet) return

        scope.launch {
            // 1. Consolidate any un-analyzed offline chats when Gemini key is available
            if (cfg.geminiApiKey.isNotBlank()) {
                learningEngine.consolidatePendingOfflineTurns {
                    refreshFromDb()
                }
            }

            // 2. Proactive web research (works BOTH with Gemini Google Search AND 100% free without API key!)
            if (!cfg.autoLearnOfflineKnowledge) return@launch
            val lastRun = learningEngine.activity.value.lastRunAtMs
            val elapsedMs = System.currentTimeMillis() - lastRun
            if (elapsedMs < IDLE_RESEARCH_INTERVAL_MS && lastRun > 0L) return@launch

            learningEngine.runProactiveWebResearch(explicitTopics = null) {
                refreshFromDb()
            }
        }
    }

    fun refreshPersonalAdvice(hasInternet: Boolean, onDone: (String?) -> Unit) {
        if (!hasInternet) {
            onDone("Conéctate a Wi-Fi para actualizar consejos.")
            return
        }
        scope.launch {
            val res = learningEngine.refreshPersonalAdvice { refreshFromDb() }
            res.fold(
                onSuccess = { onDone(null) },
                onFailure = { err -> onDone(err.message) }
            )
        }
    }

    fun exportMemoryJson(): String = memoryDb.exportBackupJson()

    fun importMemoryOrGeminiInfo(raw: String, onDone: (Int) -> Unit) {
        scope.launch(Dispatchers.IO) {
            val count = memoryDb.importBackupOrText(raw)
            refreshFromDb()
            prefs.update { it.copy(lastGeminiInteractionId = null, pendingOfflineSync = true) }
            withContext(Dispatchers.Main) { onDone(count) }
        }
    }

    fun clearConversationHistory() {
        cancelGeneration()
        scope.launch(Dispatchers.IO) {
            memoryDb.clearMessages()
            prefs.update { it.copy(lastGeminiInteractionId = null, pendingOfflineSync = false) }
            localEngine.resetConversation(memoryDb.buildStableOfflineSystemPrompt())
            _state.update {
                it.copy(
                    messages = emptyList(),
                    activeContext = "",
                    activeSearchQueries = emptyList(),
                    activeRoutingHint = "",
                    streamingReply = "",
                    errorBanner = null
                )
            }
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
        _state.update {
            it.copy(
                isThinking = false,
                activeSearchQueries = emptyList(),
                activeRoutingHint = "",
                streamingReply = ""
            )
        }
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

            // Explicit offline-safe memory & thought capture
            extractExplicitMemoryCommand(text)?.let { fact ->
                withContext(Dispatchers.IO) {
                    if (memoryDb.addMemory(fact, category = "general", source = "local") > 0L) {
                        explicitSaved.add(fact)
                    }
                }
            }
            extractExplicitThoughtCommand(text)?.let { (type, content) ->
                withContext(Dispatchers.IO) {
                    if (memoryDb.addThought(type, content, source = "local") > 0L) {
                        explicitSaved.add("${type}: $content")
                    }
                }
            }

            val userMsg = ChatMessage(
                role = "user",
                content = text.ifBlank { "[foto]" },
                engine = "user",
                imagePath = imageFile?.absolutePath
            )
            val userMsgId = withContext(Dispatchers.IO) { memoryDb.addMessage(userMsg) }
            refreshFromDb()

            val hasApiKey = config.geminiApiKey.isNotBlank()
            val installedModels = modelDownloadManager.listInstalledModels()
            val hasAnyLocalModel = installedModels.isNotEmpty() ||
                (config.localModelPath.isNotBlank() && File(config.localModelPath).exists())

            val useCloud: Boolean = when (config.routingMode) {
                AiRoutingMode.CLOUD_ONLY -> true
                AiRoutingMode.LOCAL_ONLY -> false
                AiRoutingMode.AUTO -> hasInternet && hasApiKey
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
                        "Agrega tu Gemini API key en Ajustes → Gemini Cloud (o descarga un modelo local para conversar 100% gratis).",
                        engine = "system",
                        savedMemories = explicitSaved
                    )
                    return@launch
                }
                runGeminiCloud(
                    text = text,
                    userMsgId = userMsgId,
                    imageFile = imageFile,
                    explicitSavedMemories = explicitSaved
                )
            } else {
                if (!hasAnyLocalModel) {
                    val hint = if (explicitSaved.isNotEmpty()) {
                        "Guardado en memoria local: \"${explicitSaved.first()}\". " +
                            "Para conversar localmente, descarga Qwen3 0.6B (~600 MB) en Ajustes → IA Offline."
                    } else if (!hasInternet) {
                        "Sin internet y sin modelo offline todavía. Conéctate a Wi-Fi y descarga Qwen3 0.6B (~600 MB) en Ajustes → IA Offline."
                    } else {
                        "Agrega tu Gemini API key en Ajustes → Gemini Cloud, o descarga un modelo local en Ajustes → IA Offline."
                    }
                    saveAssistantReply(hint, engine = "system", savedMemories = explicitSaved)
                    return@launch
                }
                runLocalOffline(
                    text = text,
                    userMsgId = userMsgId,
                    imageFile = imageFile,
                    hasInternet = hasInternet,
                    installedModels = installedModels,
                    explicitSavedMemories = explicitSaved
                )
            }
        }
    }

    private suspend fun runGeminiCloud(
        text: String,
        userMsgId: Long,
        imageFile: File?,
        explicitSavedMemories: List<String>
    ) {
        val config = prefs.config.value

        // Always build stateless structured multi-turn history (last 14 turns, last 4 UNTRUNCATED!)
        // so Gemini NEVER forgets option lists ("la opción 3 y la 4") or recent context across retries/switches!
        val (systemPrompt, priorTurns) = withContext(Dispatchers.IO) {
            val sys = memoryDb.buildUnifiedSystemPrompt(
                userQuery = text,
                isLocalOffline = false,
                includeRecentTranscript = false,
                enableGoogleSearch = config.enableGoogleSearch,
                excludeMessageId = userMsgId
            )
            val turns = memoryDb.getRecentTurnsForContinuity(
                maxTurns = 14,
                excludeMessageId = userMsgId
            )
            sys to turns
        }

        _state.update {
            it.copy(
                isThinking = true,
                activeSearchQueries = emptyList(),
                activeRoutingHint = "",
                streamingReply = "",
                streamingEngine = "gemini",
                errorBanner = null
            )
        }

        val rawBuilder = StringBuilder()
        val executedQueries = LinkedHashSet<String>()
        val citedSources = LinkedHashSet<String>()
        var didSearch = false
        var capturedId: String? = null
        var fatalError: String? = null

        geminiClient.streamInteraction(
            apiKey = config.geminiApiKey,
            model = config.geminiModel,
            userText = text,
            systemInstruction = systemPrompt,
            previousInteractionId = null,
            conversationHistory = priorTurns,
            imageFile = imageFile,
            enableGoogleSearch = config.enableGoogleSearch
        ).collect { event ->
            when (event) {
                is GeminiStreamEvent.InteractionCreated -> capturedId = event.interactionId
                is GeminiStreamEvent.SearchActivity -> {
                    didSearch = true
                    if (event.queries.isNotEmpty()) {
                        executedQueries.addAll(event.queries)
                    }
                    _state.update {
                        it.copy(
                            activeSearchQueries = if (executedQueries.isNotEmpty()) {
                                executedQueries.toList()
                            } else {
                                listOf("consultando Google...")
                            }
                        )
                    }
                }
                is GeminiStreamEvent.SearchCitations -> {
                    citedSources.addAll(event.sources)
                }
                is GeminiStreamEvent.TextDelta -> {
                    rawBuilder.append(event.text)
                    _state.update { it.copy(streamingReply = rawBuilder.toString()) }
                }
                is GeminiStreamEvent.Completed -> {
                    if (!event.interactionId.isNullOrBlank()) capturedId = event.interactionId
                }
                is GeminiStreamEvent.Error -> {
                    fatalError = event.message
                }
            }
        }

        if (fatalError != null) {
            _state.update {
                it.copy(
                    isThinking = false,
                    activeSearchQueries = emptyList(),
                    activeRoutingHint = "",
                    streamingReply = "",
                    errorBanner = fatalError
                )
            }
            return
        }

        val reply = rawBuilder.toString().trim().ifBlank { "(sin respuesta)" }
        prefs.update {
            it.copy(
                lastGeminiInteractionId = capturedId ?: it.lastGeminiInteractionId,
                pendingOfflineSync = false
            )
        }

        val searchBadges = buildList {
            if (didSearch || executedQueries.isNotEmpty() || citedSources.isNotEmpty()) {
                val qPart = executedQueries.firstOrNull()?.take(48)
                val srcPart = citedSources.take(2).joinToString(", ")
                val badge = buildString {
                    append("Google Search")
                    if (!qPart.isNullOrBlank()) append(": $qPart")
                    if (srcPart.isNotBlank()) append(" ($srcPart)")
                }
                add(badge)
            }
        }

        val assistantMsgId = saveAssistantReply(
            reply = reply,
            engine = "gemini",
            hasInternet = true,
            savedMemories = explicitSavedMemories,
            learnedKnowledge = searchBadges
        )

        scope.launch {
            learningEngine.reflectAndAnticipate(
                userText = text,
                assistantReply = reply,
                assistantMessageId = assistantMsgId,
                onDbUpdated = { refreshFromDb() }
            )
        }
    }

    private suspend fun runLocalOffline(
        text: String,
        userMsgId: Long,
        imageFile: File?,
        hasInternet: Boolean,
        installedModels: List<File>,
        explicitSavedMemories: List<String>
    ) {
        val config = prefs.config.value

        // 1. Multi-model smart router: select the best installed .litertlm model for this turn & available RAM
        val decision = LocalModelRouter.selectModelForTurn(
            context = appContext,
            installedModels = installedModels,
            configuredModelPath = config.localModelPath,
            currentlyLoadedPath = localEngine.currentLoadedModelPath,
            autoRouteEnabled = config.autoRouteLocalModels,
            userText = text,
            hasImage = imageFile != null
        )

        if (decision == null) {
            saveAssistantReply(
                "No se encontró ningún modelo local válido. Descarga uno en Ajustes → IA Offline.",
                engine = "system",
                savedMemories = explicitSavedMemories
            )
            return
        }

        _state.update {
            it.copy(
                isThinking = true,
                activeSearchQueries = emptyList(),
                activeRoutingHint = "${decision.tierLabel} · ${decision.reason}",
                streamingReply = "",
                streamingEngine = "local",
                errorBanner = null
            )
        }

        // 2. Free live internet access for offline models when Wi-Fi is available!
        var liveWebContext = ""
        val webBadges = mutableListOf<String>()
        if (hasInternet && config.enableFreeWebForOffline && freeWebResearcher.shouldSearchWeb(text)) {
            val cleanQuery = freeWebResearcher.buildCleanQuery(text)
            _state.update { it.copy(activeSearchQueries = listOf(cleanQuery)) }
            val webRes = freeWebResearcher.searchLiveWeb(text)
            if (webRes.hasResults) {
                liveWebContext = webRes.toCompactPromptContext(maxChars = 1_300)
                val srcLabel = webRes.sources.take(2).joinToString(", ")
                webBadges.add(
                    buildString {
                        append("Google Search (Web gratis): ${webRes.query.take(44)}")
                        if (srcLabel.isNotBlank()) append(" ($srcLabel)")
                    }
                )
                // Also save top fact into Offline Knowledge Base for future offline use!
                withContext(Dispatchers.IO) {
                    webRes.snippets.firstOrNull()?.let { top ->
                        memoryDb.addKnowledge(
                            topic = webRes.query.take(45),
                            summary = "${top.title}: ${top.body}".take(210),
                            source = "free_web_live"
                        )
                    }
                }
            }
        }

        // 3. Build stable system prompt (keeps LiteRT-LM Conversation & KV-cache ALIVE across turns!)
        val (stableSystemPrompt, turnPrompt) = withContext(Dispatchers.IO) {
            val sys = memoryDb.buildStableOfflineSystemPrompt(excludeMessageId = userMsgId)
            val prompt = memoryDb.buildOfflineTurnPrompt(
                userText = text.ifBlank { "Describe lo que ves en esta foto." },
                liveWebContext = liveWebContext,
                hadUnreadableImage = imageFile != null && !decision.supportsVision
            )
            sys to prompt
        }

        val buffer = StringBuilder()
        val result = try {
            localEngine.generateStreaming(
                modelPath = decision.modelFile.absolutePath,
                acceleratorMode = config.acceleratorMode,
                stableSystemInstruction = stableSystemPrompt,
                turnPrompt = turnPrompt,
                supportsVision = decision.supportsVision,
                tierLabel = decision.tierLabel,
                imageFile = if (decision.supportsVision) imageFile else null,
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
                // Instant 100% offline Confidente memory & interest extraction!
                val (localSavedMems, _) = withContext(Dispatchers.IO) {
                    memoryDb.extractOfflineConfidenteLearnings(text, cleaned)
                }
                prefs.update { it.copy(pendingOfflineSync = true) }

                val allSavedMems = (explicitSavedMemories + localSavedMems).distinct()
                val assistantMsgId = saveAssistantReply(
                    reply = cleaned,
                    engine = "local",
                    hasInternet = hasInternet,
                    savedMemories = allSavedMems,
                    learnedKnowledge = webBadges
                )

                // If Wi-Fi is connected, also run background learning (Gemini deep reflection or Free Web research!)
                if (hasInternet) {
                    scope.launch {
                        learningEngine.reflectAndAnticipate(
                            userText = text,
                            assistantReply = cleaned,
                            assistantMessageId = assistantMsgId,
                            onDbUpdated = { refreshFromDb() }
                        )
                    }
                }
            },
            onFailure = { err ->
                _state.update {
                    it.copy(
                        isThinking = false,
                        activeSearchQueries = emptyList(),
                        activeRoutingHint = "",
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
        hasInternet: Boolean = false,
        savedMemories: List<String> = emptyList(),
        learnedKnowledge: List<String> = emptyList()
    ): Long {
        val msg = ChatMessage(
            role = "assistant",
            content = reply,
            engine = engine,
            savedMemories = savedMemories,
            learnedKnowledge = learnedKnowledge
        )
        val insertedId = withContext(Dispatchers.IO) { memoryDb.addMessage(msg) }
        _state.update {
            it.copy(
                isThinking = false,
                activeSearchQueries = emptyList(),
                activeRoutingHint = "",
                streamingReply = ""
            )
        }
        refreshFromDb()

        val cfg = prefs.config.value
        if (cfg.autoSpeakReplies && engine != "system") {
            voiceController.speak(
                text = reply,
                config = cfg,
                hasInternet = hasInternet,
                forceLocal = engine == "local" && !hasInternet
            )
        }
        return insertedId
    }

    private fun cleanThinkingTags(raw: String): String {
        val noClosedThink = raw.replace(Regex("<think>[\\s\\S]*?</think>", RegexOption.IGNORE_CASE), "")
        val openIdx = noClosedThink.indexOf("<think>", ignoreCase = true)
        return if (openIdx >= 0) noClosedThink.substring(0, openIdx).trim() else noClosedThink.trim()
    }

    private fun extractExplicitMemoryCommand(text: String): String? {
        val patterns = listOf(
            Regex("^(?:recuerda|acuérdate|acuerdate|guarda(?:\\s+en\\s+memoria)?)\\s+que\\s+(.+)", RegexOption.IGNORE_CASE),
            Regex("^(?:remember|save)\\s+that\\s+(.+)", RegexOption.IGNORE_CASE),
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

    private fun extractExplicitThoughtCommand(text: String): Pair<String, String>? {
        val t = text.trim()
        Regex("^(?:tengo una idea|anota esta idea|idea)\\s*[:\\-]?\\s*(.+)", RegexOption.IGNORE_CASE)
            .find(t)?.let { return "idea" to it.groupValues[1].trim() }
        Regex("^(?:mi meta es|objetivo|meta)\\s*[:\\-]?\\s*(.+)", RegexOption.IGNORE_CASE)
            .find(t)?.let { return "goal" to it.groupValues[1].trim() }
        Regex("^(?:pendiente|tengo que|necesito hacer|anota pendiente)\\s*[:\\-]?\\s*(.+)", RegexOption.IGNORE_CASE)
            .find(t)?.let { return "task" to it.groupValues[1].trim() }
        return null
    }

    private companion object {
        const val IDLE_RESEARCH_INTERVAL_MS = 20 * 60 * 1_000L // 20 minutes while on Wi-Fi
    }
}
