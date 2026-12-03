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
    data class TextDelta(val text: String) : GeminiStreamEvent
    data class Completed(val interactionId: String?) : GeminiStreamEvent
    data class Error(val message: String, val isInvalidPreviousId: Boolean = false) : GeminiStreamEvent
}

/**
 * Lightweight REST client for Google's Gemini Interactions API (v1).
 * Supports both real-time SSE streaming (for chat) and unary calls (for Justin's background reflection & web research).
 */
class GeminiInteractionsClient {

    fun streamInteraction(
        apiKey: String,
        model: String,
        userText: String,
        systemInstruction: String,
        previousInteractionId: String? = null,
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
     * Non-streaming unary Interactions API v1 call used by Justin's BackgroundLearningEngine
     * for silent reflection, thought organization, and proactive Google Search web research.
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
            val text = extractOutputTextFromSteps(responseBody)
            Result.success(text)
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
        val conn = openConnection(apiKey, streaming = false, endpoint = ENDPOINT_V1BETA).apply {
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
        val steps = obj.optJSONArray("steps") ?: return null
        var lastAudioB64: String? = null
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
        return lastAudioB64?.let { Base64.decode(it, Base64.DEFAULT) }
    }

    private fun openConnection(
        apiKey: String,
        streaming: Boolean,
        endpoint: String = ENDPOINT_V1
    ): HttpURLConnection =
        (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            doInput = true
            connectTimeout = 20_000
            readTimeout = 90_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (streaming) {
                setRequestProperty("Accept", "text/event-stream")
            } else {
                setRequestProperty("Accept", "application/json")
            }
            setRequestProperty("x-goog-api-key", apiKey.trim())
        }

    private fun extractOutputTextFromSteps(rawJson: String): String {
        val obj = JSONObject(rawJson)
        val steps = obj.optJSONArray("steps") ?: return ""
        val sb = StringBuilder()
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
        return sb.toString().trim()
    }

    private suspend fun handleSsePayload(
        eventName: String?,
        rawJson: String,
        onId: suspend (String) -> Unit,
        onText: suspend (String) -> Unit,
        onCompleted: suspend (String?) -> Unit,
        onError: suspend (String) -> Unit
    ) {
        val obj = runCatching { JSONObject(rawJson) }.getOrNull() ?: return
        val eventType = obj.optString("event_type").ifBlank { eventName.orEmpty() }

        when (eventType) {
            "interaction.created" -> {
                val id = obj.optJSONObject("interaction")?.optString("id")?.takeIf { it.isNotBlank() }
                if (id != null) onId(id)
            }
            "step.start" -> {
                val step = obj.optJSONObject("step") ?: return
                if (step.optString("type") == "model_output") {
                    val content = step.optJSONArray("content") ?: return
                    for (i in 0 until content.length()) {
                        val item = content.optJSONObject(i) ?: continue
                        if (item.optString("type") == "text") {
                            val text = item.optString("text", "")
                            if (text.isNotEmpty()) onText(text)
                        }
                    }
                }
            }
            "step.delta" -> {
                val delta = obj.optJSONObject("delta") ?: return
                if (delta.optString("type") == "text") {
                    val text = delta.optString("text", "")
                    if (text.isNotEmpty()) onText(text)
                }
            }
            "interaction.completed" -> {
                val id = obj.optJSONObject("interaction")?.optString("id")?.takeIf { it.isNotBlank() }
                onCompleted(id)
            }
            "error" -> {
                val msg = obj.optJSONObject("error")?.optString("message")
                    ?: obj.optString("message", "Error en streaming de Gemini")
                onError(msg)
            }
        }
    }

    private fun buildRequestJson(
        model: String,
        userText: String,
        systemInstruction: String,
        previousInteractionId: String?,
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

        if (imageFile != null && imageFile.exists()) {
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
            root.put(
                "tools",
                JSONArray().apply {
                    put(JSONObject().apply { put("type", "google_search") })
                }
            )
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
        const val ENDPOINT_V1 = "https://generativelanguage.googleapis.com/v1/interactions"
        const val ENDPOINT_V1BETA = "https://generativelanguage.googleapis.com/v1beta/interactions"
    }
}
