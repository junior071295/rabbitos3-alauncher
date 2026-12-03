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
    val createdAt: Long = System.currentTimeMillis()
)

data class MemoryItem(
    val id: Long = 0L,
    val fact: String,
    val category: String = "general", // "profile" | "preference" | "project" | "general"
    val source: String = "manual",    // "gemini" | "local" | "manual" | "imported"
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Local SQLite vault storing:
 * 1) One continuous conversation stream shared between Gemini Cloud & Local Offline AI
 * 2) Persistent personal memories (auto-extracted or manually added)
 * 3) User's imported Gemini Context / Saved Info / Custom Instructions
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
            CREATE TABLE kv_context (
                key TEXT PRIMARY KEY,
                value TEXT NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    // ── Messages ──

    fun addMessage(msg: ChatMessage): Long {
        val values = ContentValues().apply {
            put("role", msg.role)
            put("content", msg.content)
            put("engine", msg.engine)
            put("image_path", msg.imagePath)
            put("saved_memories", JSONArray(msg.savedMemories).toString())
            put("created_at", msg.createdAt)
        }
        return writableDatabase.insert("messages", null, values)
    }

    fun getRecentMessages(limit: Int = 80): List<ChatMessage> {
        val list = mutableListOf<ChatMessage>()
        val cursor = readableDatabase.rawQuery(
            "SELECT id, role, content, engine, image_path, saved_memories, created_at " +
                "FROM messages ORDER BY id DESC LIMIT ?",
            arrayOf(limit.toString())
        )
        cursor.use { c ->
            while (c.moveToNext()) {
                val memJson = c.getString(5)
                val mems = runCatching {
                    val arr = JSONArray(memJson ?: "[]")
                    List(arr.length()) { idx -> arr.optString(idx) }.filter { it.isNotBlank() }
                }.getOrDefault(emptyList())

                list.add(
                    ChatMessage(
                        id = c.getLong(0),
                        role = c.getString(1),
                        content = c.getString(2),
                        engine = c.getString(3),
                        imagePath = c.getString(4),
                        savedMemories = mems,
                        createdAt = c.getLong(6)
                    )
                )
            }
        }
        return list.reversed()
    }

    fun clearMessages() {
        writableDatabase.delete("messages", null, null)
    }

    // ── Persistent Local Memories ──

    fun addMemory(fact: String, category: String = "general", source: String = "manual"): Long {
        val clean = fact.trim()
        if (clean.isBlank()) return -1L

        // Deduplicate near-identical facts
        val existing = getAllMemories()
        val normalized = clean.lowercase()
        if (existing.any { it.fact.trim().lowercase() == normalized }) {
            return -1L
        }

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

    fun clearAllMemories() {
        writableDatabase.delete("memories", null, null)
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

    /**
     * Lightweight on-device relevance selection so both Gemini Cloud and small offline models
     * always receive the most pertinent local memories without overflowing small context windows.
     */
    fun getRelevantMemories(query: String, maxItems: Int = 18): List<MemoryItem> {
        val all = getAllMemories()
        if (all.size <= maxItems) return all

        val queryTokens = tokenize(query)
        val scored = all.mapIndexed { idx, item ->
            val factTokens = tokenize(item.fact)
            val overlap = queryTokens.count { it in factTokens }
            val profileBoost = if (item.category == "profile") 3 else 0
            val recencyBoost = if (idx < 6) 2 else 0
            item to (overlap * 5 + profileBoost + recencyBoost)
        }

        return scored
            .sortedByDescending { it.second }
            .take(maxItems)
            .map { it.first }
    }

    // ── Gemini Personal Context (Saved Info / Gems / Bio) ──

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

    /**
     * Builds the unified Rabbit OS3 system prompt shared across Gemini Cloud and LiteRT-LM Offline.
     */
    fun buildUnifiedSystemPrompt(
        userQuery: String,
        isLocalOffline: Boolean,
        includeRecentTranscript: Boolean
    ): String {
        val geminiProfile = getGeminiContextProfile()
        val memories = getRelevantMemories(
            query = userQuery,
            maxItems = if (isLocalOffline) 10 else 25
        )

        return buildString {
            appendLine(
                "You are the user's personal pocket AI assistant running on their dedicated Rabbit r1-style device (OS3)."
            )
            appendLine(
                "Be concise, natural, direct, and helpful—optimized for voice and quick reading on a compact screen. " +
                    "Reply in the same language the user speaks (Spanish or English)."
            )
            if (!isLocalOffline) {
                appendLine(
                    "If the user shares a durable personal fact, preference, name, goal, or explicitly asks you to remember something, " +
                        "append a tag on a new line at the very end in exact format: [MEMORY: concise fact to remember]. " +
                        "Only emit [MEMORY: ...] for genuinely useful long-term facts."
                )
            }

            if (geminiProfile.isNotBlank()) {
                appendLine()
                appendLine("=== USER GEMINI CONTEXT & SAVED INFO ===")
                // Trim gently for tiny offline models so KV cache stays fast
                val limit = if (isLocalOffline) 1_200 else 6_000
                appendLine(geminiProfile.take(limit))
            }

            if (memories.isNotEmpty()) {
                appendLine()
                appendLine("=== PERSISTENT LOCAL MEMORY VAULT ===")
                memories.forEach { m ->
                    appendLine("- [${m.category}] ${m.fact}")
                }
            }

            if (includeRecentTranscript) {
                val recent = getRecentMessages(limit = if (isLocalOffline) 6 else 12)
                    .filter { it.role == "user" || it.role == "assistant" }
                if (recent.isNotEmpty()) {
                    appendLine()
                    appendLine("=== RECENT CONVERSATION CONTEXT (CONTINUITY) ===")
                    recent.forEach { msg ->
                        val label = if (msg.role == "user") "User" else "Assistant (${msg.engine})"
                        appendLine("$label: ${msg.content.take(400)}")
                    }
                }
            }
        }.trim()
    }

    // ── Backup / Import JSON ──

    fun exportBackupJson(): String {
        val root = JSONObject()
        root.put("version", 1)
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
        return root.toString(2)
    }

    fun importBackupOrText(raw: String): Int {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return 0

        // Try JSON backup format first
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
                        val fact = obj.optString("fact", "")
                        val cat = obj.optString("category", "general")
                        if (addMemory(fact, cat, "imported") > 0) imported++
                    }
                }
                return imported
            }
        }

        // Otherwise treat as bullet-list / Gemini Saved Info lines!
        var added = 0
        trimmed.lines()
            .map { it.trim().removePrefix("-").removePrefix("*").removePrefix("•").trim() }
            .filter { it.length >= 4 }
            .forEach { line ->
                if (addMemory(line, "profile", "imported") > 0) added++
            }
        return added
    }

    private fun tokenize(text: String): Set<String> =
        text.lowercase()
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 3 }
            .toSet()

    private companion object {
        const val DB_NAME = "rabbit_os3_memory.db"
        const val DB_VERSION = 1
        const val KEY_GEMINI_PROFILE = "gemini_personal_context"
    }
}
