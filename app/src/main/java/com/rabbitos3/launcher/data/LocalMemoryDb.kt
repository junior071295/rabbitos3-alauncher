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
    val source: String = "gemini_distill",
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Local SQLite vault for Justin storing:
 * 1) Unified continuous conversation stream (Gemini Cloud + LiteRT-LM Offline)
 * 2) Personal Memory Vault (user facts & preferences)
 * 3) Distilled Offline Knowledge Base (general knowledge automatically learned while online for offline RAG)
 * 4) Imported Gemini Context / Saved Info profile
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
            runCatching {
                db.execSQL("ALTER TABLE messages ADD COLUMN learned_knowledge TEXT")
            }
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

    fun getRecentMessages(limit: Int = 80): List<ChatMessage> {
        val list = mutableListOf<ChatMessage>()
        val cursor = readableDatabase.rawQuery(
            "SELECT id, role, content, engine, image_path, saved_memories, learned_knowledge, created_at " +
                "FROM messages ORDER BY id DESC LIMIT ?",
            arrayOf(limit.toString())
        )
        cursor.use { c ->
            while (c.moveToNext()) {
                val mems = parseStringList(c.getString(5))
                val knows = parseStringList(c.getString(6))
                list.add(
                    ChatMessage(
                        id = c.getLong(0),
                        role = c.getString(1),
                        content = c.getString(2),
                        engine = c.getString(3),
                        imagePath = c.getString(4),
                        savedMemories = mems,
                        learnedKnowledge = knows,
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
        if (clean.isBlank()) return -1L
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

    fun getRelevantMemories(query: String, maxItems: Int = 18): List<MemoryItem> {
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

    // ── Distilled General Knowledge for Offline RAG ──

    fun addKnowledge(topic: String, summary: String, source: String = "gemini_distill"): Long {
        val cleanTopic = topic.trim().ifBlank { "general" }
        val cleanSummary = summary.trim()
        if (cleanSummary.length < 6) return -1L

        val existing = getAllKnowledge()
        val normSummary = cleanSummary.lowercase()
        if (existing.any { it.summary.trim().lowercase() == normSummary }) return -1L

        val values = ContentValues().apply {
            put("topic", cleanTopic)
            put("summary", cleanSummary)
            put("source", source)
            put("created_at", System.currentTimeMillis())
        }
        // Keep local knowledge store lean & fast (cap at 300 most recent cards)
        val rowId = writableDatabase.insert("knowledge", null, values)
        if (existing.size >= 300) {
            writableDatabase.execSQL(
                "DELETE FROM knowledge WHERE id NOT IN (SELECT id FROM knowledge ORDER BY created_at DESC LIMIT 300)"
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

    /**
     * Local on-device RAG retrieval: picks the top general knowledge cards matching the user's
     * offline question so a compact local model (Qwen3/Gemma) can answer with up-to-date facts
     * distilled automatically while Justin was online!
     */
    fun getRelevantKnowledge(query: String, maxItems: Int = 8): List<KnowledgeItem> {
        val all = getAllKnowledge()
        if (all.isEmpty()) return emptyList()
        val queryTokens = tokenize(query)

        return all.mapIndexed { idx, item ->
            val tokens = tokenize("${item.topic} ${item.summary}")
            val overlap = queryTokens.count { it in tokens }
            val recencyBoost = if (idx < 4) 1 else 0
            item to (overlap * 6 + recencyBoost)
        }
            .filter { it.second > 0 || queryTokens.isEmpty() }
            .sortedByDescending { it.second }
            .take(maxItems)
            .map { it.first }
    }

    // ── Gemini Personal Context ──

    fun getGeminiContextProfile(): String {
        val cursor = readableDatabase.rawQuery(
            "SELECT value FROM kv_context WHERE key = ?",
            arrayOf(KEY_GEMINI_PROFILE)
        )
        cursor.use { c ->
            if (c.moveToFirst()) return c.getString(0) ?: ""
        }
        return ""
    }

    fun setGeminiContextProfile(text: String) {
        val values = ContentValues().apply {
            put("key", KEY_GEMINI_PROFILE)
            put("value", text.trim())
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict(
            "kv_context",
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    // ── Unified System Prompt Builder (Online Gemini & Offline LiteRT-LM) ──

    fun buildUnifiedSystemPrompt(
        userQuery: String,
        isLocalOffline: Boolean,
        includeRecentTranscript: Boolean,
        enableAutoLearnKnowledge: Boolean = true
    ): String {
        val geminiProfile = getGeminiContextProfile()
        val memories = getRelevantMemories(
            query = userQuery,
            maxItems = if (isLocalOffline) 8 else 24
        )
        val offlineKnowledge = if (isLocalOffline) {
            getRelevantKnowledge(query = userQuery, maxItems = 8)
        } else {
            emptyList()
        }

        return buildString {
            appendLine(
                "You are Justin, the user's personal pocket AI assistant running natively on their dedicated Pixel 4a."
            )
            appendLine(
                "Be warm, sharp, concise, and natural—optimized for voice and quick reading. " +
                    "Always reply in the same language the user speaks (Spanish or English)."
            )

            if (!isLocalOffline) {
                appendLine(
                    "If the user shares a durable personal fact, preference, name, or asks you to remember something, " +
                        "append on a new line at the end: [MEMORY: concise personal fact]."
                )
                if (enableAutoLearnKnowledge) {
                    appendLine(
                        "If your answer contains a useful, reusable general-knowledge fact, up-to-date news summary, " +
                            "definition, or practical tip that would help Justin's offline AI later, ALSO append at most 1-2 lines at the end: " +
                            "[KNOWLEDGE: short topic | concise reusable fact under 180 chars]."
                    )
                }
            }

            if (geminiProfile.isNotBlank()) {
                appendLine()
                appendLine("=== USER GEMINI CONTEXT & SAVED INFO ===")
                val limit = if (isLocalOffline) 900 else 6_000
                appendLine(geminiProfile.take(limit))
            }

            if (memories.isNotEmpty()) {
                appendLine()
                appendLine("=== PERSONAL LOCAL MEMORY ===")
                memories.forEach { m ->
                    appendLine("- ${m.fact}")
                }
            }

            if (offlineKnowledge.isNotEmpty()) {
                appendLine()
                appendLine("=== GENERAL KNOWLEDGE LEARNED ONLINE (USE WHEN RELEVANT) ===")
                offlineKnowledge.forEach { k ->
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
                        appendLine("$label: ${msg.content.take(360)}")
                    }
                }
            }
        }.trim()
    }

    // ── Backup / Import JSON ──

    fun exportBackupJson(): String {
        val root = JSONObject()
        root.put("version", 2)
        root.put("assistant", "Justin")
        root.put("exported_at", System.currentTimeMillis())
        root.put("gemini_context", getGeminiContextProfile())

        val memArr = JSONArray()
        getAllMemories().forEach { m ->
            memArr.put(
                JSONObject().apply {
                    put("fact", m.fact)
                    put("category", m.category)
                    put("source", m.source)
                    put("created_at", m.createdAt)
                }
            )
        }
        root.put("memories", memArr)

        val knowArr = JSONArray()
        getAllKnowledge().forEach { k ->
            knowArr.put(
                JSONObject().apply {
                    put("topic", k.topic)
                    put("summary", k.summary)
                    put("source", k.source)
                    put("created_at", k.createdAt)
                }
            )
        }
        root.put("knowledge", knowArr)
        return root.toString(2)
    }

    fun importBackupOrText(raw: String): Int {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return 0

        if (trimmed.startsWith("{")) {
            val parsed = runCatching { JSONObject(trimmed) }.getOrNull()
            if (parsed != null) {
                var imported = 0
                val profile = parsed.optString("gemini_context", "")
                if (profile.isNotBlank()) {
                    setGeminiContextProfile(profile)
                    imported++
                }
                val memArr = parsed.optJSONArray("memories")
                if (memArr != null) {
                    for (i in 0 until memArr.length()) {
                        val obj = memArr.optJSONObject(i) ?: continue
                        if (addMemory(obj.optString("fact", ""), obj.optString("category", "general"), "imported") > 0) {
                            imported++
                        }
                    }
                }
                val knowArr = parsed.optJSONArray("knowledge")
                if (knowArr != null) {
                    for (i in 0 until knowArr.length()) {
                        val obj = knowArr.optJSONObject(i) ?: continue
                        if (addKnowledge(obj.optString("topic", "general"), obj.optString("summary", ""), "imported") > 0) {
                            imported++
                        }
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
        const val DB_VERSION = 2
        const val KEY_GEMINI_PROFILE = "gemini_personal_context"
    }
}
