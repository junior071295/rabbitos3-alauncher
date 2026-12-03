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
    val savedMemories: List<String> = emptyList(),
    val savedThoughts: List<String> = emptyList(),
    val savedKnowledge: List<String> = emptyList(),
    val anticipatedTopics: List<String> = emptyList()
)

/**
 * Justin's autonomous online-to-offline background learning brain.
 * - After every online conversation turn: extracts personal memories, organizes goals/ideas/tasks,
 *   updates Justin's Living Portrait of the user, and queues anticipatory follow-up topics.
 * - While online: proactively uses Gemini + Google Search to research related topics and distill
 *   up-to-date Offline Knowledge Cards into SQLite so LiteRT-LM Offline gets smarter every day.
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
     * Runs silently after an online chat turn to learn about the user, organize their thoughts,
     * and trigger anticipatory web research on related topics.
     */
    suspend fun reflectAndAnticipate(
        userText: String,
        assistantReply: String,
        assistantMessageId: Long,
        onDbUpdated: () -> Unit
    ): ReflectionOutcome = withContext(Dispatchers.IO) {
        val cfg = prefs.config.value
        if (cfg.geminiApiKey.isBlank() || !cfg.autoLearnOfflineKnowledge) {
            return@withContext ReflectionOutcome()
        }

        mutex.withLock {
            _activity.value = _activity.value.copy(
                isActive = true,
                statusText = "Analizando y organizando ideas..."
            )

            val currentPortrait = memoryDb.getLivingPortrait()
            val existingMemories = memoryDb.getAllMemories().take(20).joinToString("\n") { "- ${it.fact}" }
            val existingThoughts = memoryDb.getAllThoughts().filter { !it.done }.take(12)
                .joinToString("\n") { "- [${it.type}] ${it.content}" }

            val reflectionPrompt = buildString {
                appendLine("Analyze this conversation turn between the User and Justin, and extract durable learnings in Spanish (or match user language).")
                appendLine()
                appendLine("CURRENT LIVING PORTRAIT OF USER:")
                appendLine(currentPortrait.ifBlank { "(none yet)" })
                appendLine()
                appendLine("EXISTING MEMORIES (do not duplicate):")
                appendLine(existingMemories.ifBlank { "(none)" })
                appendLine()
                appendLine("EXISTING OPEN THOUGHTS (do not duplicate):")
                appendLine(existingThoughts.ifBlank { "(none)" })
                appendLine()
                appendLine("LATEST TURN:")
                appendLine("User: ${userText.take(1_200)}")
                appendLine("Justin: ${assistantReply.take(1_600)}")
                appendLine()
                appendLine("Return ONLY valid raw JSON (no markdown fences) with this exact schema:")
                appendLine(
                    """
                    {
                      "memories": ["short durable personal fact about the user, preferences, relationships, work, habits"],
                      "thoughts": [{"type": "goal|idea|task|reflection", "content": "organized thought, task, goal or idea mentioned"}],
                      "knowledge": [{"topic": "short topic", "summary": "reusable general fact/tip from this turn under 180 chars"}],
                      "portrait_update": "concise 3-5 sentence evolving portrait of who the user is, their personality, goals & style (or empty string if nothing new to refine)",
                      "anticipated_topics": ["1 to 2 specific related topics Justin should proactively research on Google Search to be smarter next time & offline"],
                      "advice": "optional 1-2 sentence warm, practical personal advice tailored to the user's current goals/thoughts (or empty string)"
                    }
                    """.trimIndent()
                )
            }

            // Use ultra-fast gemini-3.5-flash-lite for instant post-turn structured reflection
            val res = geminiClient.createInteractionUnary(
                apiKey = cfg.geminiApiKey,
                model = REFLECTION_MODEL,
                userText = reflectionPrompt,
                systemInstruction = "You are Justin's memory consolidation & thought organization engine. Return ONLY valid JSON.",
                enableGoogleSearch = false
            )

            val savedMemories = mutableListOf<String>()
            val savedThoughts = mutableListOf<String>()
            val savedKnowledge = mutableListOf<String>()
            val anticipatedTopics = mutableListOf<String>()

            res.onSuccess { raw ->
                val json = extractJsonObject(raw)
                if (json != null) {
                    json.optJSONArray("memories")?.let { arr ->
                        for (i in 0 until arr.length()) {
                            val fact = arr.optString(i, "").trim()
                            if (fact.length >= 4 && memoryDb.addMemory(fact, "general", "justin_auto") > 0L) {
                                savedMemories.add(fact)
                            }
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
                }
            }

            if (anticipatedTopics.isNotEmpty()) {
                val merged = (anticipatedTopics + memoryDb.getAnticipatedTopics()).distinct().take(12)
                memoryDb.setAnticipatedTopics(merged)
            }

            // Persist visible annotations onto the chat bubble
            if (savedMemories.isNotEmpty() || savedKnowledge.isNotEmpty() || savedThoughts.isNotEmpty()) {
                val memAnnotations = savedMemories + savedThoughts.map { "Pensamiento ($it)" }
                memoryDb.updateMessageAnnotations(assistantMessageId, memAnnotations, savedKnowledge)
                onDbUpdated()
            }

            // Step 2: Proactive anticipatory web research right away on the top anticipated topic!
            var researchedCount = 0
            if (anticipatedTopics.isNotEmpty() && cfg.enableGoogleSearch) {
                val topicToResearch = anticipatedTopics.first()
                _activity.value = _activity.value.copy(
                    isActive = true,
                    statusText = "Investigando en la web: $topicToResearch..."
                )
                researchedCount = researchTopicsInternal(
                    apiKey = cfg.geminiApiKey,
                    model = cfg.geminiModel,
                    topics = listOf(topicToResearch),
                    maxCards = 4
                )
                // Remove researched topic from pending queue
                val remaining = memoryDb.getAnticipatedTopics().filterNot { it.equals(topicToResearch, ignoreCase = true) }
                memoryDb.setAnticipatedTopics(remaining)
                if (researchedCount > 0) {
                    onDbUpdated()
                }
            }

            val summaryParts = buildList {
                if (savedMemories.isNotEmpty()) add("+${savedMemories.size} mem")
                if (savedThoughts.isNotEmpty()) add("+${savedThoughts.size} ideas")
                val totalKnow = savedKnowledge.size + researchedCount
                if (totalKnow > 0) add("+$totalKnow offline")
            }

            _activity.value = LearningActivityState(
                isActive = false,
                statusText = null,
                lastSummary = summaryParts.takeIf { it.isNotEmpty() }?.joinToString(" · "),
                lastRunAtMs = System.currentTimeMillis()
            )

            ReflectionOutcome(
                savedMemories = savedMemories,
                savedThoughts = savedThoughts,
                savedKnowledge = savedKnowledge,
                anticipatedTopics = anticipatedTopics
            )
        }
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
                statusText = "Investigando en la web (${combined.first().take(28)})..."
            )

            val saved = researchTopicsInternal(
                apiKey = cfg.geminiApiKey,
                model = cfg.geminiModel,
                topics = combined,
                maxCards = 8
            )

            // Clear researched pending topics
            if (pending.isNotEmpty()) {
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
     * organized thoughts/goals/tasks, memories, and recent chats.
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

            val portrait = memoryDb.getLivingPortrait()
            val thoughts = memoryDb.getAllThoughts().filter { !it.done }.take(12)
                .joinToString("\n") { "- [${it.type}] ${it.content}" }
            val memories = memoryDb.getAllMemories().take(15).joinToString("\n") { "- ${it.fact}" }
            val recent = memoryDb.getRecentMessages(8).joinToString("\n") { "${it.role}: ${it.content.take(200)}" }

            val prompt = buildString {
                appendLine("You are Justin, the user's trusted personal advisor and friend.")
                appendLine("Based on what you know about the user, their active goals, tasks, ideas, and recent chats, write a concise, warm, honest, and actionable personal advice note in Spanish (3-4 sentences max).")
                appendLine("Focus on helping them organize their mind, prioritize what matters most right now, and take one concrete next step.")
                appendLine()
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
            appendLine("Use Google Search to research up-to-date, practical, high-value information about these topics:")
            topics.forEach { appendLine("- $it") }
            appendLine()
            appendLine("Distill up to $maxCards compact, factual, reusable offline reference notes in Spanish.")
            appendLine("Return ONLY valid raw JSON (no markdown fences):")
            appendLine("""{"cards": [{"topic": "short topic", "summary": "dense, accurate, useful fact or advice under 200 chars"}]}""")
        }

        val res = geminiClient.createInteractionUnary(
            apiKey = apiKey,
            model = model,
            userText = prompt,
            systemInstruction = "You are Justin's proactive web researcher. Always use Google Search to gather fresh, accurate facts and distill them cleanly into JSON.",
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
