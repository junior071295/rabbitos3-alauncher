package com.rabbitos3.launcher.ai

import com.rabbitos3.launcher.data.AiRoutingMode
import com.rabbitos3.launcher.data.LauncherPrefs
import com.rabbitos3.launcher.data.LocalMemoryDb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class LearningActivityState(
    val isActive: Boolean = false,
    val statusText: String? = null,
    val lastSummary: String? = null,
    val lastRunAtMs: Long = 0L
)

data class ReflectionOutcome(
    val contextUpdated: Boolean = false,
    val savedMemories: List<String> = emptyList(),
    val updatedMemories: List<String> = emptyList(),
    val savedThoughts: List<String> = emptyList(),
    val savedKnowledge: List<String> = emptyList(),
    val anticipatedTopics: List<String> = emptyList()
)

/**
 * Justin's autonomous Confidente memory consolidation & web-learning brain.
 * Works BOTH with Gemini Cloud AND in 100% local/offline-model mode (via FreeWebResearcher):
 * - After every online chat turn: analyzes recent turns + existing context to maintain a living
 *   Active Context, save personal stories/people/emotions/preferences, update changed facts in place,
 *   auto-check completed tasks, and queue topics of interest to research proactively.
 * - Whenever Wi-Fi is connected (even with ZERO Gemini API key!): proactively researches topics
 *   inspired by your conversations and saves Offline Knowledge Cards into SQLite.
 */
class BackgroundLearningEngine(
    private val memoryDb: LocalMemoryDb,
    private val prefs: LauncherPrefs,
    private val geminiClient: GeminiInteractionsClient,
    private val freeWebResearcher: FreeWebResearcher = FreeWebResearcher()
) {
    private val mutex = Mutex()

    private val _activity = MutableStateFlow(LearningActivityState())
    val activity: StateFlow<LearningActivityState> = _activity.asStateFlow()

    /**
     * Runs silently after an online chat turn to consolidate natural conversational context,
     * evolve Confidente memories & thoughts, and run anticipatory web research.
     */
    suspend fun reflectAndAnticipate(
        userText: String,
        assistantReply: String,
        assistantMessageId: Long,
        onDbUpdated: () -> Unit
    ): ReflectionOutcome = withContext(Dispatchers.IO) {
        val cfg = prefs.config.value
        if (cfg.geminiApiKey.isBlank()) {
            // Pure local mode with Wi-Fi: still research queued topics on the free web!
            if (cfg.autoLearnOfflineKnowledge && cfg.enableFreeWebForOffline) {
                researchTopPendingFreeLocked(onDbUpdated)
            }
            return@withContext ReflectionOutcome()
        }

        mutex.withLock {
            _activity.value = _activity.value.copy(
                isActive = true,
                statusText = "Guardando contexto y memorias..."
            )

            val outcome = consolidateRecentConversationLocked(
                apiKey = cfg.geminiApiKey,
                fallbackModel = cfg.geminiModel,
                latestTurnHint = "User: ${userText.take(1_200)}\nJustin: ${assistantReply.take(1_600)}",
                assistantMessageId = assistantMessageId,
                onDbUpdated = onDbUpdated
            )

            // Step 2: Proactive anticipatory web research right away on the top anticipated topic
            var researchedCount = 0
            if (cfg.autoLearnOfflineKnowledge && outcome.anticipatedTopics.isNotEmpty()) {
                val topicToResearch = outcome.anticipatedTopics.first()
                _activity.value = _activity.value.copy(
                    isActive = true,
                    statusText = "Investigando sobre: $topicToResearch..."
                )
                researchedCount = if (cfg.enableGoogleSearch && cfg.routingMode != AiRoutingMode.LOCAL_ONLY) {
                    val googleCount = researchTopicsWithGemini(
                        apiKey = cfg.geminiApiKey,
                        model = cfg.geminiModel,
                        topics = listOf(topicToResearch),
                        maxCards = 4
                    )
                    if (googleCount > 0) googleCount
                    else researchTopicsFree(listOf(topicToResearch), maxPerTopic = 3)
                } else {
                    researchTopicsFree(listOf(topicToResearch), maxPerTopic = 3)
                }

                val remaining = memoryDb.getAnticipatedTopics()
                    .filterNot { it.equals(topicToResearch, ignoreCase = true) }
                memoryDb.setAnticipatedTopics(remaining)
                if (researchedCount > 0) {
                    onDbUpdated()
                }
            }

            val summaryParts = buildList {
                if (outcome.contextUpdated) add("contexto al día")
                val memCount = outcome.savedMemories.size + outcome.updatedMemories.size
                if (memCount > 0) add("+$memCount mem")
                if (outcome.savedThoughts.isNotEmpty()) add("+${outcome.savedThoughts.size} ideas")
                val totalKnow = outcome.savedKnowledge.size + researchedCount
                if (totalKnow > 0) add("+$totalKnow web/offline")
            }

            _activity.value = LearningActivityState(
                isActive = false,
                statusText = null,
                lastSummary = summaryParts.takeIf { it.isNotEmpty() }?.joinToString(" · "),
                lastRunAtMs = System.currentTimeMillis()
            )

            outcome
        }
    }

    /**
     * When Wi-Fi comes back after chatting offline, consolidates any un-analyzed offline turns
     * into Active Context, Confidente Memories, Thoughts, and Living Portrait so nothing is lost.
     */
    suspend fun consolidatePendingOfflineTurns(onDbUpdated: () -> Unit): Boolean = withContext(Dispatchers.IO) {
        val cfg = prefs.config.value
        if (cfg.geminiApiKey.isBlank()) return@withContext false

        mutex.withLock {
            val lastAnalyzedId = memoryDb.getLastAnalyzedMessageId()
            val pending = memoryDb.getMessagesAfterId(lastAnalyzedId, limit = 16)
            if (pending.size < 2) return@withContext false

            _activity.value = _activity.value.copy(
                isActive = true,
                statusText = "Sincronizando contexto offline..."
            )
            val latestAssistantId = pending.lastOrNull { it.role == "assistant" }?.id ?: pending.last().id
            val outcome = consolidateRecentConversationLocked(
                apiKey = cfg.geminiApiKey,
                fallbackModel = cfg.geminiModel,
                latestTurnHint = pending.joinToString("\n") { msg ->
                    val who = if (msg.role == "user") "User" else "Justin (${msg.engine})"
                    "$who: ${msg.content.take(500)}"
                },
                assistantMessageId = latestAssistantId,
                onDbUpdated = onDbUpdated
            )
            _activity.value = LearningActivityState(
                isActive = false,
                statusText = null,
                lastSummary = if (outcome.contextUpdated) "Contexto offline sincronizado" else _activity.value.lastSummary,
                lastRunAtMs = System.currentTimeMillis()
            )
            outcome.contextUpdated || outcome.savedMemories.isNotEmpty()
        }
    }

    private suspend fun researchTopPendingFreeLocked(onDbUpdated: () -> Unit) {
        mutex.withLock {
            val pending = memoryDb.getAnticipatedTopics()
            val topic = pending.firstOrNull() ?: return
            _activity.value = _activity.value.copy(
                isActive = true,
                statusText = "Investigando gratis: $topic..."
            )
            val count = researchTopicsFree(listOf(topic), maxPerTopic = 3)
            val remaining = pending.filterNot { it.equals(topic, ignoreCase = true) }
            memoryDb.setAnticipatedTopics(remaining)
            if (count > 0) onDbUpdated()
            _activity.value = LearningActivityState(
                isActive = false,
                statusText = null,
                lastSummary = if (count > 0) "+$count fichas web gratis" else _activity.value.lastSummary,
                lastRunAtMs = System.currentTimeMillis()
            )
        }
    }

    private suspend fun consolidateRecentConversationLocked(
        apiKey: String,
        fallbackModel: String,
        latestTurnHint: String,
        assistantMessageId: Long,
        onDbUpdated: () -> Unit
    ): ReflectionOutcome {
        val currentActiveContext = memoryDb.getActiveContext()
        val currentPortrait = memoryDb.getLivingPortrait()
        val existingMemories = memoryDb.getAllMemories().take(30)
            .joinToString("\n") { "[id=${it.id}] ${it.fact}" }
        val existingThoughts = memoryDb.getAllThoughts().filter { !it.done }.take(15)
            .joinToString("\n") { "[id=${it.id}] [${it.type}] ${it.content}" }
        val recentWindow = memoryDb.getRecentMessages(limit = 8)
            .filter { it.role == "user" || it.role == "assistant" }
            .joinToString("\n") { msg ->
                val who = if (msg.role == "user") "User" else "Justin"
                "$who: ${msg.content.take(700)}"
            }

        val reflectionPrompt = buildString {
            appendLine("You are Justin's Confidente memory & conversational continuity engine.")
            appendLine("Analyze the conversation below and save EVERYTHING needed so Justin can be a true, attentive confidant who remembers people, feelings, stories, options discussed, decisions made, and open threads naturally across days—both online and offline.")
            appendLine("Write all saved items in the user's language (Spanish if the user speaks Spanish).")
            appendLine()
            appendLine("CURRENT ACTIVE CONVERSATION CONTEXT:")
            appendLine(currentActiveContext.ifBlank { "(none yet)" })
            appendLine()
            appendLine("CURRENT LIVING PORTRAIT OF USER:")
            appendLine(currentPortrait.ifBlank { "(none yet)" })
            appendLine()
            appendLine("EXISTING MEMORIES WITH IDs (do NOT duplicate; use memories_to_update if a fact evolved or changed):")
            appendLine(existingMemories.ifBlank { "(none)" })
            appendLine()
            appendLine("EXISTING OPEN THOUGHTS/TASKS WITH IDs (do NOT duplicate; list finished ones in completed_thought_ids):")
            appendLine(existingThoughts.ifBlank { "(none)" })
            appendLine()
            appendLine("RECENT CONVERSATION WINDOW:")
            appendLine(recentWindow.ifBlank { latestTurnHint })
            appendLine()
            appendLine("Rules:")
            appendLine("1. ALWAYS produce a crisp, up-to-date `working_context` (3 to 6 short bullets) capturing: current topic, concrete options/decisions/names/details on the table right now, user's emotional state/intent, and what naturally comes next.")
            appendLine("2. Save durable personal details in `memories` (people in their life, relationships, stories, worries, passions, preferences, projects, routines). If an existing memory changed, put it in `memories_to_update` with its numeric `id`.")
            appendLine("3. Extract goals, ideas, tasks, or personal reflections into `thoughts`, and mark resolved ones in `completed_thought_ids`.")
            appendLine("4. Distill reusable factual takeaways (including web-searched answers) into `knowledge`.")
            appendLine("5. Suggest 1 specific topic in `anticipated_topics` that genuinely matches what the user is into right now so Justin can proactively learn more online for them.")
            appendLine()
            appendLine("Return ONLY valid raw JSON (no markdown code fences, no extra prose):")
            appendLine(
                """
                {
                  "working_context": "- Tema actual: ...\n- Detalles, personas y opciones activas: ...\n- Qué sigue: ...",
                  "memories": ["durable personal fact, person, story, preference or feeling"],
                  "memories_to_update": [{"id": 12, "fact": "updated replacement fact"}],
                  "thoughts": [{"type": "goal|idea|task|reflection", "content": "organized thought"}],
                  "completed_thought_ids": [3],
                  "knowledge": [{"topic": "short topic", "summary": "reusable fact under 200 chars"}],
                  "portrait_update": "concise 3-5 sentence evolving portrait of who the user is, their people, goals, mood & style (or empty string if unchanged)",
                  "anticipated_topics": ["1 specific topic Justin should proactively research online to be smarter next time & offline"],
                  "advice": "optional 1-2 sentence warm, honest personal advice tailored to what the user is going through (or empty string)"
                }
                """.trimIndent()
            )
        }

        val json = callStructuredReflectionWithFallback(apiKey, fallbackModel, reflectionPrompt)

        var contextUpdated = false
        val savedMemories = mutableListOf<String>()
        val updatedMemories = mutableListOf<String>()
        val savedThoughts = mutableListOf<String>()
        val savedKnowledge = mutableListOf<String>()
        val anticipatedTopics = mutableListOf<String>()

        if (json != null) {
            val workingCtx = json.optString("working_context", "").trim()
            if (workingCtx.length >= 12) {
                memoryDb.setActiveContext(workingCtx)
                contextUpdated = true
            }

            json.optJSONArray("memories_to_update")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optLong("id", -1L)
                    val newFact = obj.optString("fact", "").trim()
                    if (id > 0L && newFact.length >= 4 && memoryDb.updateMemory(id, newFact)) {
                        updatedMemories.add("Actualizado: $newFact")
                    }
                }
            }

            json.optJSONArray("memories")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val fact = arr.optString(i, "").trim()
                    if (fact.length >= 4 && memoryDb.addMemory(fact, "general", "justin_auto") > 0L) {
                        savedMemories.add(fact)
                    }
                }
            }

            json.optJSONArray("completed_thought_ids")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val id = arr.optLong(i, -1L)
                    if (id > 0L) memoryDb.toggleThoughtDone(id, true)
                }
            }

            json.optJSONArray("thoughts")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val type = obj.optString("type", "idea")
                    val content = obj.optString("content", "").trim()
                    if (content.length >= 4 && memoryDb.addThought(type, content, "auto") > 0L) {
                        savedThoughts.add("${type.lowercase()}: $content")
                    }
                }
            }

            json.optJSONArray("knowledge")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val topic = obj.optString("topic", "general").trim()
                    val summary = obj.optString("summary", "").trim()
                    if (summary.length >= 8 && memoryDb.addKnowledge(topic, summary, "auto_turn") > 0L) {
                        savedKnowledge.add("$topic: $summary")
                    }
                }
            }

            val portraitUpdate = json.optString("portrait_update", "").trim()
            if (portraitUpdate.length >= 25) {
                memoryDb.setLivingPortrait(portraitUpdate)
            }

            val advice = json.optString("advice", "").trim()
            if (advice.length >= 15) {
                memoryDb.setDailyAdvice(advice)
            }

            json.optJSONArray("anticipated_topics")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val topic = arr.optString(i, "").trim()
                    if (topic.length >= 3) anticipatedTopics.add(topic)
                }
            }

            if (assistantMessageId > memoryDb.getLastAnalyzedMessageId()) {
                memoryDb.setLastAnalyzedMessageId(assistantMessageId)
            }
        }

        if (anticipatedTopics.isNotEmpty()) {
            val merged = (anticipatedTopics + memoryDb.getAnticipatedTopics()).distinct().take(12)
            memoryDb.setAnticipatedTopics(merged)
        }

        if (savedMemories.isNotEmpty() || updatedMemories.isNotEmpty() || savedKnowledge.isNotEmpty() || savedThoughts.isNotEmpty()) {
            val memAnnotations = savedMemories + updatedMemories + savedThoughts.map { "Pensamiento ($it)" }
            memoryDb.updateMessageAnnotations(assistantMessageId, memAnnotations, savedKnowledge)
        }
        if (contextUpdated || savedMemories.isNotEmpty() || updatedMemories.isNotEmpty() || savedThoughts.isNotEmpty() || savedKnowledge.isNotEmpty()) {
            onDbUpdated()
        }

        return ReflectionOutcome(
            contextUpdated = contextUpdated,
            savedMemories = savedMemories,
            updatedMemories = updatedMemories,
            savedThoughts = savedThoughts,
            savedKnowledge = savedKnowledge,
            anticipatedTopics = anticipatedTopics
        )
    }

    private suspend fun callStructuredReflectionWithFallback(
        apiKey: String,
        fallbackModel: String,
        prompt: String
    ): JSONObject? {
        val sys = "You are Justin's structured Confidente context & memory consolidation engine. Output ONLY a single valid JSON object."
        val modelsToTry = listOf(REFLECTION_MODEL, fallbackModel).distinct()
        for (model in modelsToTry) {
            val res = geminiClient.createInteractionUnary(
                apiKey = apiKey,
                model = model,
                userText = prompt,
                systemInstruction = sys,
                enableGoogleSearch = false
            )
            val parsed = res.getOrNull()?.let { extractJsonObject(it) }
            if (parsed != null) return parsed
        }
        return null
    }

    /**
     * Proactively investigates pending anticipated topics + user's study topics & open goals
     * on the live web and distills offline knowledge cards.
     * Works BOTH with Gemini Google Search AND 100% free via DuckDuckGo/Wikipedia without API key!
     */
    suspend fun runProactiveWebResearch(
        explicitTopics: String? = null,
        onDbUpdated: () -> Unit
    ): Result<Int> = withContext(Dispatchers.IO) {
        val cfg = prefs.config.value

        mutex.withLock {
            val pending = memoryDb.getAnticipatedTopics()
            val goals = memoryDb.getAllThoughts().filter { !it.done }.take(3).map { it.content }
            val userTopics = (explicitTopics?.takeIf { it.isNotBlank() } ?: cfg.studyTopics)
                .split(",", "\n")
                .map { it.trim() }
                .filter { it.length >= 3 }

            val combined = (pending + goals + userTopics).distinct().take(5)
            if (combined.isEmpty()) {
                return@withContext Result.success(0)
            }

            _activity.value = _activity.value.copy(
                isActive = true,
                statusText = "Investigando en la web (${combined.first().take(28)})..."
            )

            val useGeminiSearch = cfg.geminiApiKey.isNotBlank() &&
                cfg.enableGoogleSearch &&
                cfg.routingMode != AiRoutingMode.LOCAL_ONLY

            var saved = if (useGeminiSearch) {
                researchTopicsWithGemini(
                    apiKey = cfg.geminiApiKey,
                    model = cfg.geminiModel,
                    topics = combined,
                    maxCards = 8
                )
            } else {
                0
            }

            // Free web research fallback (or primary when in 100% local mode / no Gemini API key!)
            if (saved == 0) {
                saved = researchTopicsFree(combined.take(3), maxPerTopic = 3)
            }

            if (pending.isNotEmpty() && saved > 0) {
                memoryDb.setAnticipatedTopics(emptyList())
            }

            onDbUpdated()
            _activity.value = LearningActivityState(
                isActive = false,
                statusText = null,
                lastSummary = if (saved > 0) "+$saved notas investigadas" else "Conocimiento al día",
                lastRunAtMs = System.currentTimeMillis()
            )
            Result.success(saved)
        }
    }

    /**
     * Synthesizes warm, tailored personal advice from the user's Living Portrait,
     * active context, organized thoughts/goals/tasks, memories, and recent chats.
     */
    suspend fun refreshPersonalAdvice(onDbUpdated: () -> Unit): Result<String> = withContext(Dispatchers.IO) {
        val cfg = prefs.config.value
        if (cfg.geminiApiKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Agrega tu Gemini API key en Ajustes para consejos generados en la nube, o platícalo directo con Justin offline."))
        }

        mutex.withLock {
            _activity.value = _activity.value.copy(
                isActive = true,
                statusText = "Preparando consejo personalizado..."
            )

            val activeContext = memoryDb.getActiveContext()
            val portrait = memoryDb.getLivingPortrait()
            val thoughts = memoryDb.getAllThoughts().filter { !it.done }.take(12)
                .joinToString("\n") { "- [${it.type}] ${it.content}" }
            val memories = memoryDb.getAllMemories().take(15).joinToString("\n") { "- ${it.fact}" }
            val recent = memoryDb.getRecentMessages(8).joinToString("\n") { "${it.role}: ${it.content.take(240)}" }

            val prompt = buildString {
                appendLine("Eres Justin, el confidente personal y amigo cercano del usuario.")
                appendLine("Con base en lo que conoces de su vida, su contexto actual, sus metas, dudas y pláticas recientes, escribe un consejo personal cálido, honesto y práctico en español (3-4 frases máximo).")
                appendLine("Ayúdale a ordenar su mente, enfocarse en lo que más importa hoy y dar un paso concreto.")
                appendLine()
                appendLine("CONTEXTO ACTIVO:\n${activeContext.ifBlank { "(ninguno)" }}")
                appendLine("RETRATO: ${portrait.ifBlank { "(aprendiendo)" }}")
                appendLine("METAS Y PENDIENTES:\n${thoughts.ifBlank { "(ninguno)" }}")
                appendLine("MEMORIAS:\n${memories.ifBlank { "(ninguna)" }}")
                appendLine("PLÁTICAS RECIENTES:\n${recent.ifBlank { "(ninguna)" }}")
            }

            val res = geminiClient.createInteractionUnary(
                apiKey = cfg.geminiApiKey,
                model = cfg.geminiModel,
                userText = prompt,
                systemInstruction = "Sé cálido, honesto, empático y directo. Sin rodeos.",
                enableGoogleSearch = false
            )

            _activity.value = _activity.value.copy(isActive = false, statusText = null)

            res.map { advice ->
                val clean = advice.trim()
                if (clean.isNotBlank()) {
                    memoryDb.setDailyAdvice(clean)
                    onDbUpdated()
                }
                clean
            }
        }
    }

    private suspend fun researchTopicsWithGemini(
        apiKey: String,
        model: String,
        topics: List<String>,
        maxCards: Int
    ): Int {
        val prompt = buildString {
            appendLine("USE THE `google_search` TOOL right now to search the live web for up-to-date, accurate, high-value information about these topics:")
            topics.forEach { appendLine("- $it") }
            appendLine()
            appendLine("After searching Google, distill up to $maxCards compact, factual, reusable offline reference notes in Spanish.")
            appendLine("Return ONLY valid raw JSON (no markdown fences):")
            appendLine("""{"cards": [{"topic": "short topic", "summary": "dense, accurate, fresh fact or advice under 200 chars"}]}""")
        }

        val res = geminiClient.createInteractionUnary(
            apiKey = apiKey,
            model = model,
            userText = prompt,
            systemInstruction = "You are Justin's proactive web researcher. You MUST invoke `google_search` to gather fresh real-world information and output ONLY valid JSON.",
            enableGoogleSearch = true
        )

        var saved = 0
        res.onSuccess { raw ->
            val json = extractJsonObject(raw)
            val arr = json?.optJSONArray("cards")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val topic = obj.optString("topic", "general").trim()
                    val summary = obj.optString("summary", "").trim()
                    if (summary.length >= 8 && memoryDb.addKnowledge(topic, summary, "web_research") > 0L) {
                        saved++
                    }
                }
            } else {
                val fallbackTopic = topics.firstOrNull().orEmpty().ifBlank { "web" }
                raw.lines()
                    .map { it.trim().removePrefix("-").removePrefix("*").removePrefix("•").trim() }
                    .filter { it.length in 20..240 && !it.startsWith("{") && !it.startsWith("}") }
                    .take(maxCards)
                    .forEach { line ->
                        if (memoryDb.addKnowledge(fallbackTopic, line, "web_research") > 0L) saved++
                    }
            }
        }
        return saved
    }

    private suspend fun researchTopicsFree(topics: List<String>, maxPerTopic: Int): Int {
        var saved = 0
        for (topic in topics) {
            val cards = freeWebResearcher.researchTopicForOfflineCards(topic, maxCards = maxPerTopic)
            for ((t, summary) in cards) {
                if (memoryDb.addKnowledge(t, summary, "free_web") > 0L) {
                    saved++
                }
            }
        }
        return saved
    }

    private fun extractJsonObject(raw: String): JSONObject? {
        val cleaned = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching { JSONObject(cleaned.substring(start, end + 1)) }.getOrNull()
    }

    private companion object {
        const val REFLECTION_MODEL = "gemini-3.5-flash-lite"
    }
}
