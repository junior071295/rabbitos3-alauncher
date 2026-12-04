package com.rabbitos3.launcher.ai

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

sealed interface GeminiStreamEvent {
    data class InteractionCreated(val interactionId: String) : GeminiStreamEvent
    data class SearchActivity(val queries: List<String>) : GeminiStreamEvent
    data class SearchCitations(val sources: List<String>) : GeminiStreamEvent
    data class TextDelta(val text: String) : GeminiStreamEvent
    data class Completed(val interactionId: String?) : GeminiStreamEvent
    data class Error(val message: String, val isInvalidPreviousId: Boolean = false) : GeminiStreamEvent
}

/**
 * Lightweight REST client for Google's Gemini Interactions API (v1beta, Api-Revision: 2026-05-20).
 * Supports:
 * - Real-time SSE streaming with live Google Search grounding (`google_search` + `url_context`),
 *   emitting live search queries & citations as they happen
 * - Unary calls for Justin's context consolidation, memory evolution, and proactive web research
 * - Gemini 3.8 Neural TTS (`gemini-3.8-flash-lite-tts` / `gemini-3.8-flash-tts`) returning WAV audio
 */
class GeminiInteractionsClient {

    fun streamInteraction(
        apiKey: String,
        model: String,
        userText: String,
        systemInstruction: String,
        previousInteractionId: String? = null,
        conversationHistory: List<Pair<String, String>> = emptyList(),
        imageFile: File? = null,
        enableGoogleSearch: Boolean = true
    ): Flow<GeminiStreamEvent> = flow {
        val conn = openConnection(apiKey, streaming = true)
        try {
            val payload = buildRequestJson(
                model = model,
                userText = userText,
                systemInstruction = systemInstruction,
                previousInteractionId = previousInteractionId,
                conversationHistory = conversationHistory,
                imageFile = imageFile,
                enableGoogleSearch = enableGoogleSearch,
                stream = true
            )

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val statusCode = conn.responseCode
            if (statusCode !in 200..299) {
                val errBody = runCatching {
                    conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                }.getOrNull().orEmpty()
                val friendly = parseApiError(statusCode, errBody)
                val invalidPrev = previousInteractionId != null &&
                    (errBody.contains("previous_interaction_id", ignoreCase = true) ||
                        statusCode == 400 || statusCode == 404)
                emit(GeminiStreamEvent.Error(friendly, isInvalidPreviousId = invalidPrev))
                return@flow
            }

            var capturedId: String? = null
            val seenSources = LinkedHashSet<String>()

            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                val dataBuffer = StringBuilder()
                var currentEventName: String? = null

                while (true) {
                    val line = reader.readLine() ?: break
                    when {
                        line.startsWith("event:") -> {
                            currentEventName = line.removePrefix("event:").trim()
                        }
                        line.startsWith("data:") -> {
                            if (dataBuffer.isNotEmpty()) dataBuffer.append('\n')
                            dataBuffer.append(line.removePrefix("data:").trim())
                        }
                        line.isBlank() -> {
                            if (dataBuffer.isNotEmpty()) {
                                val rawJson = dataBuffer.toString()
                                dataBuffer.clear()
                                if (rawJson != "[DONE]") {
                                    handleSsePayload(
                                        eventName = currentEventName,
                                        rawJson = rawJson,
                                        onId = { id ->
                                            capturedId = id
                                            emit(GeminiStreamEvent.InteractionCreated(id))
                                        },
                                        onSearchQueries = { queries ->
                                            emit(GeminiStreamEvent.SearchActivity(queries))
                                        },
                                        onCitations = { citations ->
                                            val added = citations.filter { seenSources.add(it) }
                                            if (added.isNotEmpty()) {
                                                emit(GeminiStreamEvent.SearchCitations(seenSources.toList()))
                                            }
                                        },
                                        onText = { chunk ->
                                            if (chunk.isNotEmpty()) {
                                                emit(GeminiStreamEvent.TextDelta(chunk))
                                            }
                                        },
                                        onCompleted = { id ->
                                            if (!id.isNullOrBlank()) capturedId = id
                                        },
                                        onError = { msg ->
                                            emit(GeminiStreamEvent.Error(msg))
                                        }
                                    )
                                }
                            }
                            currentEventName = null
                        }
                    }
                }
            }

            emit(GeminiStreamEvent.Completed(capturedId))
        } catch (e: Exception) {
            emit(GeminiStreamEvent.Error(e.message ?: "Error de red con Gemini"))
        } finally {
            conn.disconnect()
        }
    }.flowOn(Dispatchers.IO)

    /**
     * Non-streaming unary Interactions API call used by Justin's BackgroundLearningEngine
     * for per-turn context consolidation, memory updates, and proactive Google Search research.
     */
    suspend fun createInteractionUnary(
        apiKey: String,
        model: String,
        userText: String,
        systemInstruction: String,
        enableGoogleSearch: Boolean = false
    ): Result<String> = withContext(Dispatchers.IO) {
        val conn = openConnection(apiKey, streaming = false)
        try {
            val payload = buildRequestJson(
                model = model,
                userText = userText,
                systemInstruction = systemInstruction,
                previousInteractionId = null,
                imageFile = null,
                enableGoogleSearch = enableGoogleSearch,
                stream = false
            )
            payload.put("store", false)

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val statusCode = conn.responseCode
            if (statusCode !in 200..299) {
                val errBody = runCatching {
                    conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                }.getOrNull().orEmpty()
                return@withContext Result.failure(IllegalStateException(parseApiError(statusCode, errBody)))
            }

            val responseBody = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val text = extractOutputText(responseBody)
            if (text.isBlank()) {
                Result.failure(IllegalStateException("Respuesta vacía de Gemini"))
            } else {
                Result.success(text)
            }
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Synthesizes expressive natural human speech using Gemini 3.8 TTS
     * (`gemini-3.8-flash-lite-tts` or `gemini-3.8-flash-tts`) via Interactions API v1beta.
     * Returns raw WAV (audio/wav, 24 kHz mono 16-bit PCM with RIFF header) bytes.
     */
    suspend fun synthesizeSpeech(
        apiKey: String,
        model: String,
        text: String,
        voice: String,
        style: String = "natural, warm, friendly conversational assistant"
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        val conn = openConnection(apiKey, streaming = false).apply {
            readTimeout = 30_000
        }
        try {
            val contentItem = JSONObject().apply {
                put("type", "text")
                put("text", text)
                if (style.isNotBlank()) {
                    put(
                        "annotations",
                        JSONArray().apply {
                            put(JSONObject().apply {
                                put("type", "speech_metadata")
                                put("style", style)
                            })
                        }
                    )
                }
            }

            val payload = JSONObject().apply {
                put("model", model)
                put("store", false)
                put(
                    "input",
                    JSONArray().apply {
                        put(JSONObject().apply {
                            put("type", "user_input")
                            put("content", JSONArray().apply { put(contentItem) })
                        })
                    }
                )
                put("response_format", JSONObject().apply { put("type", "audio") })
                put(
                    "generation_config",
                    JSONObject().apply {
                        put(
                            "speech_config",
                            JSONArray().apply {
                                put(JSONObject().apply { put("voice", voice) })
                            }
                        )
                    }
                )
            }

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val statusCode = conn.responseCode
            if (statusCode !in 200..299) {
                val errBody = runCatching {
                    conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                }.getOrNull().orEmpty()
                return@withContext Result.failure(IllegalStateException(parseApiError(statusCode, errBody)))
            }

            val responseBody = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val audioBytes = extractOutputAudioFromSteps(responseBody)
                ?: return@withContext Result.failure(IllegalStateException("Gemini TTS no devolvió audio"))
            Result.success(audioBytes)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn.disconnect()
        }
    }

    private fun extractOutputAudioFromSteps(rawJson: String): ByteArray? {
        val obj = JSONObject(rawJson)
        var lastAudioB64: String? = null

        val steps = obj.optJSONArray("steps")
        if (steps != null) {
            for (i in 0 until steps.length()) {
                val step = steps.optJSONObject(i) ?: continue
                if (step.optString("type") == "model_output") {
                    val content = step.optJSONArray("content") ?: continue
                    for (j in 0 until content.length()) {
                        val part = content.optJSONObject(j) ?: continue
                        if (part.optString("type") == "audio") {
                            val b64 = part.optString("data", "")
                            if (b64.isNotBlank()) lastAudioB64 = b64
                        }
                    }
                }
            }
        }

        if (lastAudioB64 == null) {
            val outputs = obj.optJSONArray("outputs")
            if (outputs != null) {
                for (i in 0 until outputs.length()) {
                    val part = outputs.optJSONObject(i) ?: continue
                    if (part.optString("type") == "audio") {
                        val b64 = part.optString("data", "")
                        if (b64.isNotBlank()) lastAudioB64 = b64
                    }
                }
            }
        }
        return lastAudioB64?.let { Base64.decode(it, Base64.DEFAULT) }
    }

    private fun openConnection(
        apiKey: String,
        streaming: Boolean
    ): HttpURLConnection {
        val targetUrl = if (streaming) "$ENDPOINT_V1BETA?alt=sse" else ENDPOINT_V1BETA
        return (URL(targetUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            doInput = true
            connectTimeout = 20_000
            readTimeout = 90_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Api-Revision", API_REVISION)
            if (streaming) {
                setRequestProperty("Accept", "text/event-stream")
            } else {
                setRequestProperty("Accept", "application/json")
            }
            setRequestProperty("x-goog-api-key", apiKey.trim())
        }
    }

    private fun extractOutputText(rawJson: String): String {
        val obj = JSONObject(rawJson)
        val sb = StringBuilder()

        // New Interactions API schema (`steps[]`)
        val steps = obj.optJSONArray("steps")
        if (steps != null) {
            for (i in 0 until steps.length()) {
                val step = steps.optJSONObject(i) ?: continue
                if (step.optString("type") == "model_output") {
                    val content = step.optJSONArray("content") ?: continue
                    for (j in 0 until content.length()) {
                        val part = content.optJSONObject(j) ?: continue
                        if (part.optString("type") == "text") {
                            sb.append(part.optString("text", ""))
                        }
                    }
                }
            }
        }

        // Legacy fallback (`outputs[]`) in case server returns older revision
        if (sb.isEmpty()) {
            val outputs = obj.optJSONArray("outputs")
            if (outputs != null) {
                for (i in 0 until outputs.length()) {
                    val part = outputs.optJSONObject(i) ?: continue
                    if (part.optString("type") == "text") {
                        sb.append(part.optString("text", ""))
                    }
                }
            }
        }
        return sb.toString().trim()
    }

    private suspend fun handleSsePayload(
        eventName: String?,
        rawJson: String,
        onId: suspend (String) -> Unit,
        onSearchQueries: suspend (List<String>) -> Unit,
        onCitations: suspend (List<String>) -> Unit,
        onText: suspend (String) -> Unit,
        onCompleted: suspend (String?) -> Unit,
        onError: suspend (String) -> Unit
    ) {
        val obj = runCatching { JSONObject(rawJson) }.getOrNull() ?: return
        val eventType = obj.optString("event_type").ifBlank { eventName.orEmpty() }

        when (eventType) {
            "interaction.created", "interaction.start" -> {
                val id = obj.optJSONObject("interaction")?.optString("id")?.takeIf { it.isNotBlank() }
                    ?: obj.optString("id").takeIf { it.isNotBlank() }
                if (id != null) onId(id)
            }
            "step.start" -> {
                val step = obj.optJSONObject("step") ?: return
                when (step.optString("type")) {
                    "google_search_call" -> {
                        val queries = extractQueriesFromObject(step)
                        onSearchQueries(queries)
                    }
                    "model_output" -> {
                        val content = step.optJSONArray("content") ?: return
                        for (i in 0 until content.length()) {
                            val item = content.optJSONObject(i) ?: continue
                            if (item.optString("type") == "text") {
                                val text = item.optString("text", "")
                                if (text.isNotEmpty()) onText(text)
                                val cites = extractCitationTitles(item.optJSONArray("annotations"))
                                if (cites.isNotEmpty()) onCitations(cites)
                            }
                        }
                    }
                }
            }
            "step.delta", "content.delta" -> {
                val delta = obj.optJSONObject("delta") ?: return
                when (delta.optString("type")) {
                    "google_search_call" -> {
                        val queries = extractQueriesFromObject(delta)
                        if (queries.isNotEmpty()) onSearchQueries(queries)
                    }
                    "text" -> {
                        val text = delta.optString("text", "")
                        if (text.isNotEmpty()) onText(text)
                        val cites = extractCitationTitles(delta.optJSONArray("annotations"))
                        if (cites.isNotEmpty()) onCitations(cites)
                    }
                }
            }
            "interaction.completed", "interaction.complete" -> {
                val id = obj.optJSONObject("interaction")?.optString("id")?.takeIf { it.isNotBlank() }
                    ?: obj.optString("id").takeIf { it.isNotBlank() }
                onCompleted(id)
            }
            "error" -> {
                val msg = obj.optJSONObject("error")?.optString("message")
                    ?: obj.optString("message", "Error en streaming de Gemini")
                onError(msg)
            }
        }
    }

    private fun extractQueriesFromObject(obj: JSONObject): List<String> {
        val result = mutableListOf<String>()
        val args = obj.optJSONObject("arguments")
        val queriesArr = args?.optJSONArray("queries") ?: obj.optJSONArray("queries")
        if (queriesArr != null) {
            for (i in 0 until queriesArr.length()) {
                val q = queriesArr.optString(i, "").trim()
                if (q.isNotBlank()) result.add(q)
            }
        }
        val contentArr = obj.optJSONArray("content")
        if (contentArr != null) {
            for (i in 0 until contentArr.length()) {
                val q = contentArr.optJSONObject(i)?.optString("text", "")?.trim().orEmpty()
                if (q.isNotBlank()) result.add(q)
            }
        }
        return result.distinct()
    }

    private fun extractCitationTitles(annotations: JSONArray?): List<String> {
        if (annotations == null) return emptyList()
        val titles = mutableListOf<String>()
        for (i in 0 until annotations.length()) {
            val ann = annotations.optJSONObject(i) ?: continue
            val type = ann.optString("type", "")
            if (type.isBlank() || type == "url_citation") {
                val title = ann.optString("title", "").trim()
                    .ifBlank {
                        val url = ann.optString("url", ann.optString("uri", ""))
                        runCatching { URL(url).host.removePrefix("www.") }.getOrDefault("")
                    }
                if (title.isNotBlank()) titles.add(title)
            }
        }
        return titles.distinct()
    }

    private fun buildRequestJson(
        model: String,
        userText: String,
        systemInstruction: String,
        previousInteractionId: String?,
        conversationHistory: List<Pair<String, String>> = emptyList(),
        imageFile: File?,
        enableGoogleSearch: Boolean,
        stream: Boolean
    ): JSONObject {
        val root = JSONObject()
        root.put("model", model)
        root.put("stream", stream)

        if (systemInstruction.isNotBlank()) {
            root.put("system_instruction", systemInstruction)
        }
        if (!previousInteractionId.isNullOrBlank()) {
            root.put("previous_interaction_id", previousInteractionId)
        }

        val hasHistory = previousInteractionId.isNullOrBlank() && conversationHistory.isNotEmpty()
        if (hasHistory) {
            val steps = JSONArray()
            for ((role, contentText) in conversationHistory) {
                val trimmed = contentText.trim()
                if (trimmed.isBlank()) continue
                val stepType = if (role == "user") "user_input" else "model_output"
                steps.put(
                    JSONObject().apply {
                        put("type", stepType)
                        put(
                            "content",
                            JSONArray().apply {
                                put(JSONObject().apply {
                                    put("type", "text")
                                    put("text", trimmed)
                                })
                            }
                        )
                    }
                )
            }
            // Append current user turn (with optional inline JPEG image)
            val currentContent = JSONArray().apply {
                put(JSONObject().apply {
                    put("type", "text")
                    put("text", userText.ifBlank { "Describe lo que ves en esta imagen." })
                })
                if (imageFile != null && imageFile.exists()) {
                    val b64 = Base64.encodeToString(imageFile.readBytes(), Base64.NO_WRAP)
                    put(JSONObject().apply {
                        put("type", "image")
                        put("data", b64)
                        put("mime_type", "image/jpeg")
                    })
                }
            }
            steps.put(
                JSONObject().apply {
                    put("type", "user_input")
                    put("content", currentContent)
                }
            )
            root.put("input", steps)
        } else if (imageFile != null && imageFile.exists()) {
            val bytes = imageFile.readBytes()
            val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            root.put(
                "input",
                JSONArray().apply {
                    put(JSONObject().apply {
                        put("type", "text")
                        put("text", userText.ifBlank { "Describe lo que ves en esta imagen." })
                    })
                    put(JSONObject().apply {
                        put("type", "image")
                        put("data", b64)
                        put("mime_type", "image/jpeg")
                    })
                }
            )
        } else {
            root.put("input", userText)
        }

        if (enableGoogleSearch) {
            val tools = JSONArray().apply {
                put(JSONObject().apply { put("type", "google_search") })
                if (URL_REGEX.containsMatchIn(userText)) {
                    put(JSONObject().apply { put("type", "url_context") })
                }
            }
            root.put("tools", tools)
        }

        return root
    }

    private fun parseApiError(code: Int, rawBody: String): String {
        val parsed = runCatching {
            JSONObject(rawBody).optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
        }.getOrNull()

        return when {
            parsed != null -> "Gemini ($code): $parsed"
            code == 401 || code == 403 -> "Gemini API key inválida ($code). Revisa Ajustes → Gemini Cloud."
            code == 429 -> "Límite de Gemini alcanzado ($code). Intenta de nuevo o usa modo Offline."
            else -> "Error HTTP de Gemini ($code)"
        }
    }

    private companion object {
        const val ENDPOINT_V1BETA = "https://generativelanguage.googleapis.com/v1beta/interactions"
        const val API_REVISION = "2026-05-20"
        val URL_REGEX = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
    }
}
