package com.rabbitos3.launcher.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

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
 * 2) Personal Memory Vault (facts about the user)
 * 3) Organized Thoughts (goals, ideas, checkable tasks, reflections)
 * 4) Distilled Offline Knowledge Base (anticipatory web research for offline RAG)
 * 5) Evolving Living Portrait, Daily Advice & Gemini Saved Context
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
        val values = ContentValues().apply {
            put("saved_memories", JSONArray(savedMemories).toString())
            put("learned_knowledge", JSONArray(learnedKnowledge).toString())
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

    fun clearMessages() {
        writableDatabase.delete("messages", null, null)
    }

    // ── Persistent Personal Memories ──

    fun addMemory(fact: String, category: String = "general", source: String = "manual"): Long {
        val clean = fact.trim()
        if (clean.length < 4) return -1L
        val normalized = clean.lowercase()
        if (getAllMemories().any { it.fact.trim().lowercase() == normalized }) return -1L

        val values = ContentValues().apply {
            put("fact", clean)
            put("category", category)
            put("source", source)
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insert("memories", null, values)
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
            val recencyBoost = if (idx < 6) 2 else 0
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
        val norm = clean.lowercase()
        if (getAllThoughts().any { it.content.trim().lowercase() == norm }) return -1L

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
        val normSummary = cleanSummary.lowercase()
        if (existing.any { it.summary.trim().lowercase() == normSummary }) return -1L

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

    // ── KV Context (Gemini Saved Info, Living Portrait, Daily Advice, Research Queue) ──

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

    // ── Unified System Prompt (Online Gemini & Offline LiteRT-LM) ──

    fun buildUnifiedSystemPrompt(
        userQuery: String,
        isLocalOffline: Boolean,
        includeRecentTranscript: Boolean
    ): String {
        val geminiProfile = getGeminiContextProfile()
        val portrait = getLivingPortrait()
        val memories = getRelevantMemories(userQuery, maxItems = if (isLocalOffline) 8 else 25)
        val openThoughts = getAllThoughts().filter { !it.done }.take(if (isLocalOffline) 6 else 14)
        val relevantKnowledge = getRelevantKnowledge(userQuery, maxItems = if (isLocalOffline) 8 else 12)

        return buildString {
            appendLine(
                "You are Justin, a dedicated personal AI companion and thought-partner living on the user's Pixel 4a."
            )
            appendLine(
                "Your mission: know the user more deeply every day, keep their thoughts/goals/ideas organized, " +
                    "give genuinely thoughtful, honest, actionable advice when helpful, and answer clearly and concisely for voice or mobile reading. " +
                    "Always reply in the user's language (Spanish or English)."
            )
            if (!isLocalOffline) {
                appendLine(
                    "You have live Google Search access—use it whenever the user asks about current events, facts, tutorials, or anything worth researching."
                )
            }

            if (portrait.isNotBlank()) {
                appendLine()
                appendLine("=== JUSTIN'S EVOLVING PORTRAIT OF THE USER ===")
                appendLine(portrait.take(if (isLocalOffline) 650 else 2_000))
            }

            if (geminiProfile.isNotBlank()) {
                appendLine()
                appendLine("=== USER'S GEMINI CONTEXT & SAVED INFO ===")
                appendLine(geminiProfile.take(if (isLocalOffline) 700 else 5_000))
            }

            if (openThoughts.isNotEmpty()) {
                appendLine()
                appendLine("=== USER'S ORGANIZED THOUGHTS, GOALS & OPEN TASKS ===")
                openThoughts.forEach { t ->
                    appendLine("- [${t.type.uppercase()}] ${t.content}")
                }
            }

            if (memories.isNotEmpty()) {
                appendLine()
                appendLine("=== PERSONAL MEMORY VAULT ===")
                memories.forEach { m ->
                    appendLine("- ${m.fact}")
                }
            }

            if (relevantKnowledge.isNotEmpty()) {
                appendLine()
                appendLine("=== RESEARCHED KNOWLEDGE BASE (AVAILABLE OFFLINE TOO) ===")
                relevantKnowledge.forEach { k ->
                    appendLine("- [${k.topic}] ${k.summary}")
                }
            }

            if (includeRecentTranscript) {
                val recent = getRecentMessages(limit = if (isLocalOffline) 6 else 12)
                    .filter { it.role == "user" || it.role == "assistant" }
                if (recent.isNotEmpty()) {
                    appendLine()
                    appendLine("=== RECENT CONVERSATION CONTINUITY ===")
                    recent.forEach { msg ->
                        val label = if (msg.role == "user") "User" else "Justin (${msg.engine})"
                        appendLine("$label: ${msg.content.take(350)}")
                    }
                }
            }
        }.trim()
    }

    // ── Backup / Import JSON ──

    fun exportBackupJson(): String {
        val root = JSONObject()
        root.put("version", 3)
        root.put("assistant", "Justin")
        root.put("exported_at", System.currentTimeMillis())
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

    private fun tokenize(text: String): Set<String> =
        text.lowercase()
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 3 }
            .toSet()

    private companion object {
        const val DB_NAME = "rabbit_os3_memory.db"
        const val DB_VERSION = 3
        const val KEY_GEMINI_PROFILE = "gemini_personal_context"
        const val KEY_LIVING_PORTRAIT = "justin_living_portrait"
        const val KEY_DAILY_ADVICE = "justin_daily_advice"
        const val KEY_ANTICIPATED_TOPICS = "justin_anticipated_topics"
    }
}
