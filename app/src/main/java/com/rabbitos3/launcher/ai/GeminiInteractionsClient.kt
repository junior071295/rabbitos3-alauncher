package com.rabbitos3.launcher.ai

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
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
 * Lightweight streaming REST client for Google's Gemini Interactions API (v1).
 * Uses zero external HTTP dependencies to keep APK size minimal.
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
        val url = URL(ENDPOINT_V1)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            doInput = true
            connectTimeout = 20_000
            readTimeout = 90_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "text/event-stream")
            setRequestProperty("x-goog-api-key", apiKey.trim())
        }

        try {
            val payload = buildRequestJson(
                model = model,
                userText = userText,
                systemInstruction = systemInstruction,
                previousInteractionId = previousInteractionId,
                imageFile = imageFile,
                enableGoogleSearch = enableGoogleSearch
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
            var emittedAnyText = false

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
                                                emittedAnyText = true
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

            if (!emittedAnyText) {
                emit(GeminiStreamEvent.Completed(capturedId))
            } else {
                emit(GeminiStreamEvent.Completed(capturedId))
            }
        } catch (e: Exception) {
            emit(GeminiStreamEvent.Error(e.message ?: "Network error talking to Gemini"))
        } finally {
            conn.disconnect()
        }
    }.flowOn(Dispatchers.IO)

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
                val id = obj.optJSONObject("interaction")?.optString("id")
                    ?.takeIf { it.isNotBlank() }
                if (id != null) onId(id)
            }

            "step.start" -> {
                val step = obj.optJSONObject("step") ?: return
                if (step.optString("type") == "model_output") {
                    val content = step.optJSONArray("content")
                    if (content != null) {
                        for (i in 0 until content.length()) {
                            val item = content.optJSONObject(i) ?: continue
                            if (item.optString("type") == "text") {
                                val text = item.optString("text", "")
                                if (text.isNotEmpty()) onText(text)
                            }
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
                val interaction = obj.optJSONObject("interaction")
                val id = interaction?.optString("id")?.takeIf { it.isNotBlank() }
                onCompleted(id)
            }

            "error" -> {
                val msg = obj.optJSONObject("error")?.optString("message")
                    ?: obj.optString("message", "Gemini stream error")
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
        enableGoogleSearch: Boolean
    ): JSONObject {
        val root = JSONObject()
        root.put("model", model)
        root.put("stream", true)

        if (systemInstruction.isNotBlank()) {
            root.put("system_instruction", systemInstruction)
        }
        if (!previousInteractionId.isNullOrBlank()) {
            root.put("previous_interaction_id", previousInteractionId)
        }

        if (imageFile != null && imageFile.exists()) {
            val bytes = imageFile.readBytes()
            val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            val inputArr = JSONArray().apply {
                put(
                    JSONObject().apply {
                        put("type", "text")
                        put("text", userText.ifBlank { "Describe what you see in this image." })
                    }
                )
                put(
                    JSONObject().apply {
                        put("type", "image")
                        put("data", b64)
                        put("mime_type", "image/jpeg")
                    }
                )
            }
            root.put("input", inputArr)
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
            val json = JSONObject(rawBody)
            json.optJSONObject("error")?.optString("message")
                ?.takeIf { it.isNotBlank() }
        }.getOrNull()

        return when {
            parsed != null -> "Gemini ($code): $parsed"
            code == 401 || code == 403 -> "Invalid Gemini API key ($code). Check Settings -> Gemini."
            code == 429 -> "Gemini rate limit reached ($code). Try again or switch to Offline AI."
            else -> "Gemini HTTP error $code"
        }
    }

    private companion object {
        const val ENDPOINT_V1 = "https://generativelanguage.googleapis.com/v1/interactions"
    }
}
