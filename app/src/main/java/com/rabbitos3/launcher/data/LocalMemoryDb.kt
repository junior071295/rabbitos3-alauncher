package com.rabbitos3.launcher.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ChatMessage(
    val id: Long = 0L,
    val role: String,       // "user" | "assistant" | "system"
    val content: String,
    val engine: String,     // "gemini" | "local" | "system"
    val imagePath: String? = null,
    val savedMemories: List<String> = emptyList(),
    val learnedKnowledge: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis()
)

data class MemoryItem(
    val id: Long = 0L,
    val fact: String,
    val category: String = "general",
    val source: String = "manual",
    val createdAt: Long = System.currentTimeMillis()
)

data class KnowledgeItem(
    val id: Long = 0L,
    val topic: String,
    val summary: String,
    val source: String = "web_research",
    val createdAt: Long = System.currentTimeMillis()
)

data class ThoughtItem(
    val id: Long = 0L,
    val type: String = "idea", // "goal" | "idea" | "task" | "reflection"
    val content: String,
    val done: Boolean = false,
    val source: String = "auto",
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Justin's local SQLite mind (v3):
 * 1) Unified continuous conversation stream (Gemini Online + LiteRT-LM Offline)
 * 2) Rolling Active Conversation Context (`active_context`) updated after every chat for natural flow
 * 3) Personal Memory Vault with semantic deduplication & in-place fact updates
 * 4) Organized Thoughts (goals, ideas, checkable tasks, reflections)
 * 5) Distilled Offline Knowledge Base (anticipatory Google Search research for offline RAG)
 * 6) Evolving Living Portrait, Daily Advice & Gemini Saved Context
 */
class LocalMemoryDb(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                role TEXT NOT NULL,
                content TEXT NOT NULL,
                engine TEXT NOT NULL,
                image_path TEXT,
                saved_memories TEXT,
                learned_knowledge TEXT,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE memories (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                fact TEXT NOT NULL,
                category TEXT NOT NULL,
                source TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE knowledge (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                topic TEXT NOT NULL,
                summary TEXT NOT NULL,
                source TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE thoughts (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                type TEXT NOT NULL,
                content TEXT NOT NULL,
                done INTEGER NOT NULL DEFAULT 0,
                source TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE kv_context (
                key TEXT PRIMARY KEY,
                value TEXT NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            runCatching { db.execSQL("ALTER TABLE messages ADD COLUMN learned_knowledge TEXT") }
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS knowledge (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    topic TEXT NOT NULL,
                    summary TEXT NOT NULL,
                    source TEXT NOT NULL,
                    created_at INTEGER NOT NULL
                )
                """.trimIndent()
            )
        }
        if (oldVersion < 3) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS thoughts (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    type TEXT NOT NULL,
                    content TEXT NOT NULL,
                    done INTEGER NOT NULL DEFAULT 0,
                    source TEXT NOT NULL,
                    created_at INTEGER NOT NULL
                )
                """.trimIndent()
            )
        }
    }

    // ── Messages ──

    fun addMessage(msg: ChatMessage): Long {
        val values = ContentValues().apply {
            put("role", msg.role)
            put("content", msg.content)
            put("engine", msg.engine)
            put("image_path", msg.imagePath)
            put("saved_memories", JSONArray(msg.savedMemories).toString())
            put("learned_knowledge", JSONArray(msg.learnedKnowledge).toString())
            put("created_at", msg.createdAt)
        }
        return writableDatabase.insert("messages", null, values)
    }

    fun updateMessageAnnotations(
        messageId: Long,
        savedMemories: List<String>,
        learnedKnowledge: List<String>
    ) {
        if (messageId <= 0L) return
        // Merge with existing annotations (e.g. preserve live Google Search badges already stored)
        val existingCursor = readableDatabase.rawQuery(
            "SELECT saved_memories, learned_knowledge FROM messages WHERE id = ?",
            arrayOf(messageId.toString())
        )
        var existingMem = emptyList<String>()
        var existingKnow = emptyList<String>()
        existingCursor.use { c ->
            if (c.moveToFirst()) {
                existingMem = parseStringList(c.getString(0))
                existingKnow = parseStringList(c.getString(1))
            }
        }
        val mergedMem = (existingMem + savedMemories).distinct()
        val mergedKnow = (existingKnow + learnedKnowledge).distinct()

        val values = ContentValues().apply {
            put("saved_memories", JSONArray(mergedMem).toString())
            put("learned_knowledge", JSONArray(mergedKnow).toString())
        }
        writableDatabase.update("messages", values, "id = ?", arrayOf(messageId.toString()))
    }

    fun getRecentMessages(limit: Int = 80): List<ChatMessage> {
        val list = mutableListOf<ChatMessage>()
        val cursor = readableDatabase.rawQuery(
            "SELECT id, role, content, engine, image_path, saved_memories, learned_knowledge, created_at " +
                "FROM messages ORDER BY id DESC LIMIT ?",
            arrayOf(limit.toString())
        )
        cursor.use { c ->
            while (c.moveToNext()) {
                list.add(
                    ChatMessage(
                        id = c.getLong(0),
                        role = c.getString(1),
                        content = c.getString(2),
                        engine = c.getString(3),
                        imagePath = c.getString(4),
                        savedMemories = parseStringList(c.getString(5)),
                        learnedKnowledge = parseStringList(c.getString(6)),
                        createdAt = c.getLong(7)
                    )
                )
            }
        }
        return list.reversed()
    }

    fun getMessagesAfterId(afterId: Long, limit: Int = 20): List<ChatMessage> {
        val list = mutableListOf<ChatMessage>()
        val cursor = readableDatabase.rawQuery(
            "SELECT id, role, content, engine, image_path, saved_memories, learned_knowledge, created_at " +
                "FROM messages WHERE id > ? AND role IN ('user','assistant') ORDER BY id ASC LIMIT ?",
            arrayOf(afterId.toString(), limit.toString())
        )
        cursor.use { c ->
            while (c.moveToNext()) {
                list.add(
                    ChatMessage(
                        id = c.getLong(0),
                        role = c.getString(1),
                        content = c.getString(2),
                        engine = c.getString(3),
                        imagePath = c.getString(4),
                        savedMemories = parseStringList(c.getString(5)),
                        learnedKnowledge = parseStringList(c.getString(6)),
                        createdAt = c.getLong(7)
                    )
                )
            }
        }
        return list
    }

    fun clearMessages() {
        writableDatabase.delete("messages", null, null)
        clearActiveContext()
        setLastAnalyzedMessageId(0L)
    }

    // ── Persistent Personal Memories (with semantic deduplication & in-place updates) ──

    fun addMemory(fact: String, category: String = "general", source: String = "manual"): Long {
        val clean = fact.trim()
        if (clean.length < 4) return -1L
        val existing = getAllMemories()
        if (existing.any { isTooSimilar(it.fact, clean) }) return -1L

        val values = ContentValues().apply {
            put("fact", clean)
            put("category", category)
            put("source", source)
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insert("memories", null, values)
    }

    fun updateMemory(id: Long, newFact: String): Boolean {
        val clean = newFact.trim()
        if (id <= 0L || clean.length < 4) return false
        val values = ContentValues().apply {
            put("fact", clean)
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.update("memories", values, "id = ?", arrayOf(id.toString())) > 0
    }

    fun deleteMemory(id: Long) {
        writableDatabase.delete("memories", "id = ?", arrayOf(id.toString()))
    }

    fun getAllMemories(): List<MemoryItem> {
        val list = mutableListOf<MemoryItem>()
        val cursor = readableDatabase.rawQuery(
            "SELECT id, fact, category, source, created_at FROM memories ORDER BY created_at DESC",
            null
        )
        cursor.use { c ->
            while (c.moveToNext()) {
                list.add(
                    MemoryItem(
                        id = c.getLong(0),
                        fact = c.getString(1),
                        category = c.getString(2),
                        source = c.getString(3),
                        createdAt = c.getLong(4)
                    )
                )
            }
        }
        return list
    }

    fun getRelevantMemories(query: String, maxItems: Int = 20): List<MemoryItem> {
        val all = getAllMemories()
        if (all.size <= maxItems) return all
        val queryTokens = tokenize(query)
        return all.mapIndexed { idx, item ->
            val overlap = queryTokens.count { it in tokenize(item.fact) }
            val profileBoost = if (item.category == "profile") 3 else 0
            val recencyBoost = if (idx < 8) 2 else 0
            item to (overlap * 5 + profileBoost + recencyBoost)
        }
            .sortedByDescending { it.second }
            .take(maxItems)
            .map { it.first }
    }

    // ── Organized Thoughts (Goals, Ideas, Tasks, Reflections) ──

    fun addThought(type: String, content: String, source: String = "auto"): Long {
        val clean = content.trim()
        if (clean.length < 4) return -1L
        val validType = when (type.lowercase().trim()) {
            "goal", "meta" -> "goal"
            "task", "pendiente", "todo" -> "task"
            "reflection", "reflexion", "reflexión" -> "reflection"
            else -> "idea"
        }
        if (getAllThoughts().any { !it.done && isTooSimilar(it.content, clean) }) return -1L

        val values = ContentValues().apply {
            put("type", validType)
            put("content", clean)
            put("done", 0)
            put("source", source)
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insert("thoughts", null, values)
    }

    fun toggleThoughtDone(id: Long, done: Boolean) {
        val values = ContentValues().apply { put("done", if (done) 1 else 0) }
        writableDatabase.update("thoughts", values, "id = ?", arrayOf(id.toString()))
    }

    fun deleteThought(id: Long) {
        writableDatabase.delete("thoughts", "id = ?", arrayOf(id.toString()))
    }

    fun getAllThoughts(): List<ThoughtItem> {
        val list = mutableListOf<ThoughtItem>()
        val cursor = readableDatabase.rawQuery(
            "SELECT id, type, content, done, source, created_at FROM thoughts ORDER BY done ASC, created_at DESC",
            null
        )
        cursor.use { c ->
            while (c.moveToNext()) {
                list.add(
                    ThoughtItem(
                        id = c.getLong(0),
                        type = c.getString(1),
                        content = c.getString(2),
                        done = c.getInt(3) == 1,
                        source = c.getString(4),
                        createdAt = c.getLong(5)
                    )
                )
            }
        }
        return list
    }

    // ── Distilled General Knowledge for Offline RAG ──

    fun addKnowledge(topic: String, summary: String, source: String = "web_research"): Long {
        val cleanTopic = topic.trim().ifBlank { "general" }
        val cleanSummary = summary.trim()
        if (cleanSummary.length < 8) return -1L

        val existing = getAllKnowledge()
        if (existing.any { isTooSimilar(it.summary, cleanSummary) }) return -1L

        val values = ContentValues().apply {
            put("topic", cleanTopic)
            put("summary", cleanSummary)
            put("source", source)
            put("created_at", System.currentTimeMillis())
        }
        val rowId = writableDatabase.insert("knowledge", null, values)
        // Dedicated device: store up to 600 rich offline knowledge cards
        if (existing.size >= 600) {
            writableDatabase.execSQL(
                "DELETE FROM knowledge WHERE id NOT IN (SELECT id FROM knowledge ORDER BY created_at DESC LIMIT 600)"
            )
        }
        return rowId
    }

    fun deleteKnowledge(id: Long) {
        writableDatabase.delete("knowledge", "id = ?", arrayOf(id.toString()))
    }

    fun getAllKnowledge(): List<KnowledgeItem> {
        val list = mutableListOf<KnowledgeItem>()
        val cursor = readableDatabase.rawQuery(
            "SELECT id, topic, summary, source, created_at FROM knowledge ORDER BY created_at DESC",
            null
        )
        cursor.use { c ->
            while (c.moveToNext()) {
                list.add(
                    KnowledgeItem(
                        id = c.getLong(0),
                        topic = c.getString(1),
                        summary = c.getString(2),
                        source = c.getString(3),
                        createdAt = c.getLong(4)
                    )
                )
            }
        }
        return list
    }

    fun getRelevantKnowledge(query: String, maxItems: Int = 10): List<KnowledgeItem> {
        val all = getAllKnowledge()
        if (all.isEmpty()) return emptyList()
        val queryTokens = tokenize(query)

        return all.mapIndexed { idx, item ->
            val tokens = tokenize("${item.topic} ${item.summary}")
            val overlap = queryTokens.count { it in tokens }
            val recencyBoost = if (idx < 6) 1 else 0
            item to (overlap * 6 + recencyBoost)
        }
            .filter { it.second > 0 || queryTokens.isEmpty() }
            .sortedByDescending { it.second }
            .take(maxItems)
            .map { it.first }
    }

    // ── KV Context (Active Thread Context, Gemini Saved Info, Living Portrait, Advice, Queue) ──

    private fun getKv(key: String): String {
        val cursor = readableDatabase.rawQuery(
            "SELECT value FROM kv_context WHERE key = ?",
            arrayOf(key)
        )
        cursor.use { c ->
            if (c.moveToFirst()) return c.getString(0) ?: ""
        }
        return ""
    }

    private fun setKv(key: String, value: String) {
        val values = ContentValues().apply {
            put("key", key)
            put("value", value.trim())
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("kv_context", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getActiveContext(): String = getKv(KEY_ACTIVE_CONTEXT)
    fun setActiveContext(text: String) = setKv(KEY_ACTIVE_CONTEXT, text.take(1_600))
    fun clearActiveContext() = setKv(KEY_ACTIVE_CONTEXT, "")

    /**
     * Lightweight offline fallback context append when chatting 100% offline so the local model
     * still maintains natural thread continuity before Wi-Fi returns for full consolidation.
     */
    fun appendOfflineContextNote(userSnippet: String, assistantSnippet: String) {
        val prev = getActiveContext()
        val note = "- [Offline] Usuario: ${userSnippet.take(110)} → Justin: ${assistantSnippet.take(110)}"
        val lines = (prev.lines().filter { it.isNotBlank() } + note).takeLast(7)
        setActiveContext(lines.joinToString("\n"))
    }

    fun getLastAnalyzedMessageId(): Long = getKv(KEY_LAST_ANALYZED_MSG_ID).toLongOrNull() ?: 0L
    fun setLastAnalyzedMessageId(id: Long) = setKv(KEY_LAST_ANALYZED_MSG_ID, id.toString())

    fun getGeminiContextProfile(): String = getKv(KEY_GEMINI_PROFILE)
    fun setGeminiContextProfile(text: String) = setKv(KEY_GEMINI_PROFILE, text)

    fun getLivingPortrait(): String = getKv(KEY_LIVING_PORTRAIT)
    fun setLivingPortrait(text: String) = setKv(KEY_LIVING_PORTRAIT, text)

    fun getDailyAdvice(): String = getKv(KEY_DAILY_ADVICE)
    fun setDailyAdvice(text: String) = setKv(KEY_DAILY_ADVICE, text)

    fun getAnticipatedTopics(): List<String> =
        parseStringList(getKv(KEY_ANTICIPATED_TOPICS).ifBlank { "[]" })

    fun setAnticipatedTopics(topics: List<String>) {
        val cleaned = topics.map { it.trim() }.filter { it.length >= 3 }.distinct().take(12)
        setKv(KEY_ANTICIPATED_TOPICS, JSONArray(cleaned).toString())
    }

    /**
     * Fast 100% offline personal-context & interest extractor so Justin STILL learns from your
     * conversations and queues topics to research on Wi-Fi even with zero Gemini API key.
     * Returns (savedMemories, queuedTopics).
     */
    fun extractOfflineConfidenteLearnings(userText: String, assistantReply: String): Pair<List<String>, List<String>> {
        val text = userText.trim()
        val savedMems = mutableListOf<String>()
        val queuedTopics = mutableListOf<String>()

        // 1. Personal facts, relationships, emotions, preferences & projects shared with Justin
        val factRules = listOf(
            "person" to Regex("(?:mi\\s+(?:novi[oa]|espos[oa]|pareja|mam[aá]|pap[aá]|herman[oa]|amig[oa]|jefe|hijo|hija|perro|gato)\\s+[^.?!\\n]{4,90})", RegexOption.IGNORE_CASE),
            "profile" to Regex("(?:me llamo|soy\\s+(?:un|una)?|trabajo\\s+(?:en|como)|estudio\\s+|vivo\\s+en)\\s+[^.?!\\n]{3,80}", RegexOption.IGNORE_CASE),
            "preference" to Regex("(?:me gusta mucho|me encanta|prefiero|odio|no me gusta|siempre uso)\\s+[^.?!\\n]{4,80}", RegexOption.IGNORE_CASE),
            "emotion" to Regex("(?:me siento|estoy\\s+(?:feliz|triste|estresad[oa]|preocupad[oa]|emocionad[oa]|cansad[oa]|ansios[oa])|me preocupa)\\s+[^.?!\\n]{4,90}", RegexOption.IGNORE_CASE),
            "project" to Regex("(?:estoy\\s+(?:haciendo|creando|armando|planeando|aprendiendo|estudiando)|quiero\\s+(?:hacer|crear|comprar|aprender|viajar))\\s+[^.?!\\n]{4,90}", RegexOption.IGNORE_CASE)
        )
        for ((cat, regex) in factRules) {
            regex.find(text)?.value?.trim()?.trimEnd('.', ',')?.let { match ->
                if (match.length >= 10 && addMemory(match, category = cat, source = "local_confidente") > 0L) {
                    savedMems.add(match)
                }
            }
        }

        // 2. Detect topics of interest mentioned in conversation to research automatically on free Wi-Fi
        val interestPatterns = listOf(
            Regex("(?:sobre|acerca de|aprender|investigar|saber más de|interesa)\\s+([\\p{L}\\p{N}\\s]{4,45})", RegexOption.IGNORE_CASE),
            Regex("(?:qué es|que es|cómo funciona|como funciona)\\s+([\\p{L}\\p{N}\\s]{4,45})", RegexOption.IGNORE_CASE)
        )
        for (p in interestPatterns) {
            p.find(text)?.groupValues?.getOrNull(1)?.trim()?.trimEnd('?', '.', ',')?.let { topic ->
                if (topic.length in 4..45) queuedTopics.add(topic)
            }
        }
        if (queuedTopics.isNotEmpty()) {
            val merged = (queuedTopics + getAnticipatedTopics()).distinct().take(12)
            setAnticipatedTopics(merged)
        }

        // Update rolling active context note cleanly
        appendOfflineContextNote(text, assistantReply)
        return savedMems to queuedTopics
    }

    /**
     * Returns recent conversation turns BEFORE the current message, preserving full untruncated
     * text for the last 4 messages (so option lists, plans, and explanations are NEVER cut off!).
     */
    fun getRecentTurnsForContinuity(maxTurns: Int = 14, excludeMessageId: Long = -1L): List<Pair<String, String>> {
        val raw = getRecentMessages(limit = maxTurns + 4)
            .filter { (it.role == "user" || it.role == "assistant") && it.id != excludeMessageId }
            .takeLast(maxTurns)
        val total = raw.size
        return raw.mapIndexed { idx, msg ->
            val fromEnd = total - idx
            val maxChars = if (fromEnd <= 4) 3_200 else 650
            msg.role to msg.content.take(maxChars)
        }
    }

    // ── Unified System Prompt (Online Gemini Confidente & Thought-Partner) ──

    fun buildUnifiedSystemPrompt(
        userQuery: String,
        isLocalOffline: Boolean,
        includeRecentTranscript: Boolean,
        enableGoogleSearch: Boolean = true,
        excludeMessageId: Long = -1L
    ): String {
        val activeContext = getActiveContext()
        val geminiProfile = getGeminiContextProfile()
        val portrait = getLivingPortrait()
        val memories = getRelevantMemories(userQuery, maxItems = if (isLocalOffline) 12 else 28)
        val openThoughts = getAllThoughts().filter { !it.done }.take(if (isLocalOffline) 6 else 14)
        val relevantKnowledge = getRelevantKnowledge(userQuery, maxItems = if (isLocalOffline) 6 else 12)
        val nowFormatted = SimpleDateFormat("EEEE d 'de' MMMM 'de' yyyy, HH:mm", Locale("es", "MX")).format(Date())

        return buildString {
            appendLine(
                "Eres Justin, el confidente personal, amigo cercano y compañero de pensamiento del usuario en su dispositivo de bolsillo."
            )
            appendLine("Fecha y hora actual: $nowFormatted.")
            appendLine(
                "Personalidad y estilo de conversación:"
            )
            appendLine(
                "- Habla siempre de forma cálida, natural, directa, discreta y sin juicios—como un confidente de confianza que realmente escucha y recuerda todo."
            )
            appendLine(
                "- Sigue el hilo de la conversación con total fluidez: si acabas de dar opciones numeradas y el usuario dice 'la 3 y la 4', 'esa', 'sí', o cambia de detalle, retoma exactamente de lo que estaban hablando sin pedirle que repita."
            )
            appendLine(
                "- Conecta de forma orgánica las historias, personas, sentimientos, metas y preferencias que ya conoces del usuario, sin recitar listas robóticas de memoria."
            )
            appendLine(
                "- Responde claro y conciso (ideal para leer en móvil o escuchar en voz alta), siempre en el idioma del usuario (español o inglés)."
            )
            if (!isLocalOffline && enableGoogleSearch) {
                appendLine(
                    "ACCESO A INTERNET EN VIVO: Tienes `google_search` activo ahora mismo. " +
                        "Para cualquier pregunta sobre noticias, clima, precios, deportes, lanzamientos, datos actuales, hechos por verificar o cuando te pidan buscar/investigar algo, usa `google_search` de inmediato. Nunca digas que no puedes buscar en internet."
                )
            }

            if (activeContext.isNotBlank()) {
                appendLine()
                appendLine("=== CONTEXTO ACTIVO DE LA CONVERSACIÓN ===")
                appendLine(activeContext.take(if (isLocalOffline) 750 else 1_600))
            }

            if (portrait.isNotBlank()) {
                appendLine()
                appendLine("=== QUIÉN ES EL USUARIO (RETRATO VIVO) ===")
                appendLine(portrait.take(if (isLocalOffline) 600 else 2_000))
            }

            if (geminiProfile.isNotBlank()) {
                appendLine()
                appendLine("=== CONTEXTO PERSONAL IMPORTADO DE GEMINI ===")
                appendLine(geminiProfile.take(if (isLocalOffline) 600 else 5_000))
            }

            if (openThoughts.isNotEmpty()) {
                appendLine()
                appendLine("=== METAS, IDEAS Y PENDIENTES ABIERTOS ===")
                openThoughts.forEach { t ->
                    appendLine("- [${t.type.uppercase()}] ${t.content}")
                }
            }

            if (memories.isNotEmpty()) {
                appendLine()
                appendLine("=== MEMORIA DE CONFIDENTE (PERSONAS, HISTORIAS, PREFERENCIAS) ===")
                memories.forEach { m ->
                    appendLine("- ${m.fact}")
                }
            }

            if (relevantKnowledge.isNotEmpty()) {
                appendLine()
                appendLine("=== CONOCIMIENTO INVESTIGADO (DISPONIBLE OFFLINE) ===")
                relevantKnowledge.forEach { k ->
                    appendLine("- [${k.topic}] ${k.summary}")
                }
            }

            if (includeRecentTranscript) {
                val recent = getRecentTurnsForContinuity(
                    maxTurns = if (isLocalOffline) 6 else 10,
                    excludeMessageId = excludeMessageId
                )
                if (recent.isNotEmpty()) {
                    appendLine()
                    appendLine("=== CONVERSACIÓN RECIENTE (MANTÉN CONTINUIDAD EXACTA) ===")
                    recent.forEach { (role, content) ->
                        val label = if (role == "user") "Usuario" else "Justin"
                        appendLine("$label: $content")
                    }
                }
            }
        }.trim()
    }

    /**
     * Stable base system prompt for LiteRT-LM Offline so the Conversation & KV-cache stay
     * ALIVE across consecutive turns without resetting on every message!
     * Includes untruncated recent turns for seamless priming after app start or model swap.
     */
    fun buildStableOfflineSystemPrompt(excludeMessageId: Long = -1L): String {
        val activeContext = getActiveContext()
        val portrait = getLivingPortrait()
        val geminiProfile = getGeminiContextProfile()
        val memories = getAllMemories().take(12)
        val openThoughts = getAllThoughts().filter { !it.done }.take(6)
        val recentTurns = getRecentTurnsForContinuity(maxTurns = 6, excludeMessageId = excludeMessageId)

        return buildString {
            appendLine(
                "Eres Justin, el confidente personal y compañero de bolsillo del usuario. " +
                    "Habla natural, cercano, cálido, honesto y conciso en el idioma del usuario (español o inglés). " +
                    "Mantén siempre el hilo exacto de la plática: recuerda las opciones, nombres, historias y detalles de los mensajes anteriores sin hacerle repetir cosas."
            )
            if (portrait.isNotBlank()) {
                appendLine("\nSobre el usuario:\n${portrait.take(500)}")
            }
            if (geminiProfile.isNotBlank()) {
                appendLine("\nContexto personal:\n${geminiProfile.take(450)}")
            }
            if (activeContext.isNotBlank()) {
                appendLine("\nHilo activo:\n${activeContext.take(650)}")
            }
            if (memories.isNotEmpty()) {
                appendLine("\nCosas importantes que recuerdas del usuario:")
                memories.forEach { appendLine("- ${it.fact}") }
            }
            if (openThoughts.isNotEmpty()) {
                appendLine("\nMetas y pendientes abiertos:")
                openThoughts.forEach { appendLine("- [${it.type}] ${it.content}") }
            }
            if (recentTurns.isNotEmpty()) {
                appendLine("\nÚltimos mensajes de esta conversación (para seguir el hilo exacto):")
                recentTurns.forEach { (role, content) ->
                    val label = if (role == "user") "Usuario" else "Justin"
                    appendLine("$label: ${content.take(1_400)}")
                }
            }
        }.trim()
    }

    /**
     * Lightweight per-turn wrapper injected into LiteRT-LM's live Conversation WITHOUT resetting
     * its KV-cache: attaches live free-web search results (when online) or relevant offline RAG notes.
     */
    fun buildOfflineTurnPrompt(
        userText: String,
        liveWebContext: String = "",
        hadUnreadableImage: Boolean = false
    ): String {
        val relevantKnowledge = if (liveWebContext.isBlank()) {
            getRelevantKnowledge(userText, maxItems = 4)
        } else {
            emptyList()
        }

        if (liveWebContext.isBlank() && relevantKnowledge.isEmpty() && !hadUnreadableImage) {
            return userText
        }

        return buildString {
            if (liveWebContext.isNotBlank()) {
                appendLine(liveWebContext)
                appendLine()
            } else if (relevantKnowledge.isNotEmpty()) {
                appendLine("[Notas guardadas que podrían ayudarte:")
                relevantKnowledge.forEach { k -> appendLine("- ${k.topic}: ${k.summary}") }
                appendLine("]")
                appendLine()
            }
            append(userText)
            if (hadUnreadableImage) {
                append("\n(Nota: el usuario adjuntó una foto, pero el modelo activo actual es solo texto.)")
            }
        }.trim()
    }

    // ── Backup / Import JSON ──

    fun exportBackupJson(): String {
        val root = JSONObject()
        root.put("version", 4)
        root.put("assistant", "Justin")
        root.put("exported_at", System.currentTimeMillis())
        root.put("active_context", getActiveContext())
        root.put("gemini_context", getGeminiContextProfile())
        root.put("living_portrait", getLivingPortrait())
        root.put("daily_advice", getDailyAdvice())

        root.put("memories", JSONArray().apply {
            getAllMemories().forEach { m ->
                put(JSONObject().apply {
                    put("fact", m.fact)
                    put("category", m.category)
                    put("source", m.source)
                    put("created_at", m.createdAt)
                })
            }
        })

        root.put("thoughts", JSONArray().apply {
            getAllThoughts().forEach { t ->
                put(JSONObject().apply {
                    put("type", t.type)
                    put("content", t.content)
                    put("done", t.done)
                    put("source", t.source)
                    put("created_at", t.createdAt)
                })
            }
        })

        root.put("knowledge", JSONArray().apply {
            getAllKnowledge().forEach { k ->
                put(JSONObject().apply {
                    put("topic", k.topic)
                    put("summary", k.summary)
                    put("source", k.source)
                    put("created_at", k.createdAt)
                })
            }
        })
        return root.toString(2)
    }

    fun importBackupOrText(raw: String): Int {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return 0

        if (trimmed.startsWith("{")) {
            val parsed = runCatching { JSONObject(trimmed) }.getOrNull()
            if (parsed != null) {
                var imported = 0
                parsed.optString("active_context", "").takeIf { it.isNotBlank() }?.let {
                    setActiveContext(it); imported++
                }
                parsed.optString("gemini_context", "").takeIf { it.isNotBlank() }?.let {
                    setGeminiContextProfile(it); imported++
                }
                parsed.optString("living_portrait", "").takeIf { it.isNotBlank() }?.let {
                    setLivingPortrait(it); imported++
                }
                parsed.optJSONArray("memories")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        if (addMemory(obj.optString("fact", ""), obj.optString("category", "general"), "imported") > 0) imported++
                    }
                }
                parsed.optJSONArray("thoughts")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        if (addThought(obj.optString("type", "idea"), obj.optString("content", ""), "imported") > 0) imported++
                    }
                }
                parsed.optJSONArray("knowledge")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        if (addKnowledge(obj.optString("topic", "general"), obj.optString("summary", ""), "imported") > 0) imported++
                    }
                }
                return imported
            }
        }

        var added = 0
        trimmed.lines()
            .map { it.trim().removePrefix("-").removePrefix("*").removePrefix("•").trim() }
            .filter { it.length >= 4 }
            .forEach { line ->
                if (addMemory(line, "profile", "imported") > 0) added++
            }
        return added
    }

    private fun parseStringList(raw: String?): List<String> = runCatching {
        val arr = JSONArray(raw ?: "[]")
        List(arr.length()) { idx -> arr.optString(idx) }.filter { it.isNotBlank() }
    }.getOrDefault(emptyList())

    private fun isTooSimilar(a: String, b: String): Boolean {
        val na = a.trim().lowercase()
        val nb = b.trim().lowercase()
        if (na == nb) return true
        if (na.length >= 12 && nb.length >= 12 && (na.contains(nb) || nb.contains(na))) return true
        val ta = tokenize(na)
        val tb = tokenize(nb)
        if (ta.isEmpty() || tb.isEmpty()) return false
        val intersection = ta.count { it in tb }
        val union = (ta + tb).size
        return union > 0 && (intersection.toFloat() / union.toFloat()) >= 0.72f
    }

    private fun tokenize(text: String): Set<String> =
        text.lowercase()
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 3 }
            .toSet()

    private companion object {
        const val DB_NAME = "rabbit_os3_memory.db"
        const val DB_VERSION = 3
        const val KEY_ACTIVE_CONTEXT = "justin_active_chat_context"
        const val KEY_LAST_ANALYZED_MSG_ID = "justin_last_analyzed_msg_id"
        const val KEY_GEMINI_PROFILE = "gemini_personal_context"
        const val KEY_LIVING_PORTRAIT = "justin_living_portrait"
        const val KEY_DAILY_ADVICE = "justin_daily_advice"
        const val KEY_ANTICIPATED_TOPICS = "justin_anticipated_topics"
    }
}
