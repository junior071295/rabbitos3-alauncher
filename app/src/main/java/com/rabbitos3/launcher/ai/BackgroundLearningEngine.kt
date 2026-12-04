package com.rabbitos3.launcher.ai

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
 * Justin's autonomous context-consolidation & online-to-offline background learning brain.
 * - After EVERY chat turn: analyzes the recent conversation window + existing context to maintain a
 *   natural, living Working Context (`active_context`), extract durable personal memories, update
 *   outdated facts in place, organize goals/ideas/tasks, auto-check completed items, and refine the
 *   Living Portrait.
 * - When returning online after offline chats: catches up on un-analyzed offline turns automatically.
 * - Proactively uses Gemini + live Google Search to research related topics and distill fresh
 *   Offline Knowledge Cards into SQLite so LiteRT-LM Offline gets smarter every day.
 */
class BackgroundLearningEngine(
    private val memoryDb: LocalMemoryDb,
    private val prefs: LauncherPrefs,
    private val geminiClient: GeminiInteractionsClient
) {
    private val mutex = Mutex()

    private val _activity = MutableStateFlow(LearningActivityState())
    val activity: StateFlow<LearningActivityState> = _activity.asStateFlow()

    /**
     * Runs silently after every online chat turn to consolidate natural conversational context,
     * evolve memories & thoughts, and (if enabled) run anticipatory Google Search research.
     */
    suspend fun reflectAndAnticipate(
        userText: String,
        assistantReply: String,
        assistantMessageId: Long,
        onDbUpdated: () -> Unit
    ): ReflectionOutcome = withContext(Dispatchers.IO) {
        val cfg = prefs.config.value
        if (cfg.geminiApiKey.isBlank()) {
            return@withContext ReflectionOutcome()
        }

        mutex.withLock {
            _activity.value = _activity.value.copy(
                isActive = true,
                statusText = "Actualizando contexto y memoria..."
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
            if (cfg.autoLearnOfflineKnowledge && cfg.enableGoogleSearch && outcome.anticipatedTopics.isNotEmpty()) {
                val topicToResearch = outcome.anticipatedTopics.first()
                _activity.value = _activity.value.copy(
                    isActive = true,
                    statusText = "Investigando en Google: $topicToResearch..."
                )
                researchedCount = researchTopicsInternal(
                    apiKey = cfg.geminiApiKey,
                    model = cfg.geminiModel,
                    topics = listOf(topicToResearch),
                    maxCards = 4
                )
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
     * into Active Context, Memories, Thoughts, and Living Portrait so nothing is ever lost.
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
                    "$who: ${msg.content.take(450)}"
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
                "$who: ${msg.content.take(500)}"
            }

        val reflectionPrompt = buildString {
            appendLine("You are Justin's memory & conversational context engine.")
            appendLine("Analyze the conversation below and update what Justin needs in order to follow this chat NATURALLY on future turns (both online and offline), without losing details, decisions, names, projects, preferences, or follow-ups.")
            appendLine("Write all saved items in the user's language (Spanish if the user speaks Spanish).")
            appendLine()
            appendLine("CURRENT ACTIVE CONVERSATION CONTEXT:")
            appendLine(currentActiveContext.ifBlank { "(none yet)" })
            appendLine()
            appendLine("CURRENT LIVING PORTRAIT OF USER:")
            appendLine(currentPortrait.ifBlank { "(none yet)" })
            appendLine()
            appendLine("EXISTING MEMORIES WITH IDs (do NOT duplicate; use memories_to_update if a fact changed):")
            appendLine(existingMemories.ifBlank { "(none)" })
            appendLine()
            appendLine("EXISTING OPEN THOUGHTS/TASKS WITH IDs (do NOT duplicate; list finished ones in completed_thought_ids):")
            appendLine(existingThoughts.ifBlank { "(none)" })
            appendLine()
            appendLine("RECENT CONVERSATION WINDOW:")
            appendLine(recentWindow.ifBlank { latestTurnHint })
            appendLine()
            appendLine("Rules:")
            appendLine("1. ALWAYS produce a crisp, up-to-date `working_context` (3 to 6 short bullet lines) capturing: current topic, concrete details/names/numbers/decisions already established, user's current intent/mood, and open threads so the next message continues effortlessly.")
            appendLine("2. Only add genuinely durable personal facts to `memories` (skip greetings or temporary one-off noise). If the user corrected or updated an existing memory, put it in `memories_to_update` with its numeric `id`.")
            appendLine("3. Extract goals, ideas, tasks, or reflections into `thoughts`, and mark resolved ones in `completed_thought_ids`.")
            appendLine("4. Distill reusable factual takeaways (including web-searched answers) into `knowledge`.")
            appendLine()
            appendLine("Return ONLY valid raw JSON (no markdown code fences, no extra prose):")
            appendLine(
                """
                {
                  "working_context": "- Tema actual: ...\n- Detalles clave y decisiones: ...\n- Pendiente / qué sigue: ...",
                  "memories": ["durable personal fact about the user"],
                  "memories_to_update": [{"id": 12, "fact": "updated replacement fact"}],
                  "thoughts": [{"type": "goal|idea|task|reflection", "content": "organized thought"}],
                  "completed_thought_ids": [3],
                  "knowledge": [{"topic": "short topic", "summary": "reusable fact under 200 chars"}],
                  "portrait_update": "concise 3-5 sentence evolving portrait of who the user is, style & goals (or empty string if unchanged)",
                  "anticipated_topics": ["1 specific topic Justin should proactively search on Google to be smarter next time & offline"],
                  "advice": "optional 1-2 sentence warm, practical personal advice tailored to current context (or empty string)"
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

            // Update existing memories that evolved or changed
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

            // Auto-complete resolved tasks/goals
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

        // Persist visible annotations onto the chat bubble (merging with any Google Search badges)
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
        val sys = "You are Justin's structured context & memory consolidation engine. Output ONLY a single valid JSON object."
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
     * on the live web via Gemini + Google Search and distills offline knowledge cards.
     */
    suspend fun runProactiveWebResearch(
        explicitTopics: String? = null,
        onDbUpdated: () -> Unit
    ): Result<Int> = withContext(Dispatchers.IO) {
        val cfg = prefs.config.value
        if (cfg.geminiApiKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Configura tu Gemini API key en Ajustes."))
        }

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
                statusText = "Buscando en Google (${combined.first().take(28)})..."
            )

            val saved = researchTopicsInternal(
                apiKey = cfg.geminiApiKey,
                model = cfg.geminiModel,
                topics = combined,
                maxCards = 8
            )

            if (pending.isNotEmpty() && saved > 0) {
                memoryDb.setAnticipatedTopics(emptyList())
            }

            onDbUpdated()
            _activity.value = LearningActivityState(
                isActive = false,
                statusText = null,
                lastSummary = if (saved > 0) "+$saved notas de Google" else "Conocimiento al día",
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
            return@withContext Result.failure(IllegalStateException("Configura tu Gemini API key en Ajustes."))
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
            val recent = memoryDb.getRecentMessages(8).joinToString("\n") { "${it.role}: ${it.content.take(200)}" }

            val prompt = buildString {
                appendLine("You are Justin, the user's trusted personal advisor and friend.")
                appendLine("Based on what you know about the user, their active conversation context, goals, tasks, and recent chats, write a concise, warm, honest, and actionable personal advice note in Spanish (3-4 sentences max).")
                appendLine("Focus on helping them organize their mind, prioritize what matters most right now, and take one concrete next step.")
                appendLine()
                appendLine("ACTIVE CONTEXT:\n${activeContext.ifBlank { "(none)" }}")
                appendLine("PORTRAIT: ${portrait.ifBlank { "(learning)" }}")
                appendLine("OPEN THOUGHTS & GOALS:\n${thoughts.ifBlank { "(none)" }}")
                appendLine("MEMORIES:\n${memories.ifBlank { "(none)" }}")
                appendLine("RECENT CHATS:\n${recent.ifBlank { "(none)" }}")
            }

            val res = geminiClient.createInteractionUnary(
                apiKey = cfg.geminiApiKey,
                model = cfg.geminiModel,
                userText = prompt,
                systemInstruction = "Be deeply helpful, clear, empathetic, and direct. No fluff.",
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

    private suspend fun researchTopicsInternal(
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
                // Fallback: extract bullet lines if grounded model returned prose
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
