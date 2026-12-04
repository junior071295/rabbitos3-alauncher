package com.rabbitos3.launcher.ai

import android.app.ActivityManager
import android.content.Context
import java.io.File
import java.util.Locale

enum class LocalModelTier(val label: String) {
    FAST("Rápido"),
    SMART("Inteligente"),
    FLAGSHIP("Profundo")
}

data class InstalledModelCapability(
    val file: File,
    val tier: LocalModelTier,
    val supportsVision: Boolean,
    val estimatedRamNeededGb: Float
)

data class ModelRoutingDecision(
    val modelFile: File,
    val tierLabel: String,
    val reason: String,
    val supportsVision: Boolean,
    val isSwapping: Boolean
)

/**
 * Automatic multi-model offline router for Justin.
 * Inspects all downloaded `.litertlm` models + live available RAM and selects the ideal model:
 * - Short follow-ups ("la opción 3 y la 4", "sí", "cuéntame más") keep the currently warm model
 *   so LiteRT-LM keeps its live KV-cache with zero swap delay.
 * - Photo attachments offline route to a vision-capable model (Gemma 4 E2B/E4B) if installed & RAM permits.
 * - Deep reasoning, coding, complex planning, or long personal reflections route to SMART/FLAGSHIP
 *   only when free RAM safely accommodates it (preventing OOM on 6 GB devices like Pixel 4a).
 * - Quick everyday chat routes to FAST (Qwen3 0.6B) for snappy startup and low battery draw.
 */
object LocalModelRouter {

    fun classify(file: File): InstalledModelCapability {
        val name = file.name.lowercase(Locale.US)
        val sizeGb = file.length().toFloat() / (1024f * 1024f * 1024f)

        val tier = when {
            name.contains("e4b") || name.contains("4b") || name.contains("7b") || name.contains("8b") || sizeGb >= 3.3f ->
                LocalModelTier.FLAGSHIP
            name.contains("e2b") || name.contains("2b") || name.contains("3b") || name.contains("gemma") || sizeGb >= 1.4f ->
                LocalModelTier.SMART
            else -> LocalModelTier.FAST
        }

        val supportsVision = name.contains("gemma-4") || name.contains("gemma4") ||
            name.contains("vision") || name.contains("multimodal")

        // Conservative RAM requirement (model weights + KV cache + runtime overhead)
        val ramNeededGb = when (tier) {
            LocalModelTier.FLAGSHIP -> 4.3f
            LocalModelTier.SMART -> 2.3f
            LocalModelTier.FAST -> 0.9f
        }

        return InstalledModelCapability(
            file = file,
            tier = tier,
            supportsVision = supportsVision,
            estimatedRamNeededGb = ramNeededGb
        )
    }

    fun selectModelForTurn(
        context: Context,
        installedModels: List<File>,
        configuredModelPath: String,
        currentlyLoadedPath: String?,
        autoRouteEnabled: Boolean,
        userText: String,
        hasImage: Boolean
    ): ModelRoutingDecision? {
        val validModels = installedModels.filter { it.exists() && it.length() > 1_000_000L }
        if (validModels.isEmpty()) return null

        val configuredFile = validModels.firstOrNull { it.absolutePath == configuredModelPath }
            ?: validModels.first()

        // If user disabled automatic multi-model routing OR only 1 model is installed, use configured model
        if (!autoRouteEnabled || validModels.size == 1) {
            val cap = classify(configuredFile)
            return ModelRoutingDecision(
                modelFile = configuredFile,
                tierLabel = cap.tier.label,
                reason = "Modelo seleccionado",
                supportsVision = cap.supportsVision,
                isSwapping = currentlyLoadedPath != null && currentlyLoadedPath != configuredFile.absolutePath
            )
        }

        val freeRamGb = getAvailableRamGb(context)
        val caps = validModels.map { classify(it) }
        val loadedCap = caps.firstOrNull { it.file.absolutePath == currentlyLoadedPath }

        // Keep models that safely fit in current free RAM (or the already-loaded model, whose RAM is already counted)
        fun fitsInRam(cap: InstalledModelCapability): Boolean {
            if (loadedCap != null && cap.file.absolutePath == loadedCap.file.absolutePath) return true
            val effectiveFree = freeRamGb + (loadedCap?.estimatedRamNeededGb ?: 0f) * 0.75f
            return effectiveFree >= cap.estimatedRamNeededGb
        }

        val safeCaps = caps.filter { fitsInRam(it) }.ifEmpty {
            listOf(caps.minBy { it.estimatedRamNeededGb })
        }

        // 1. Photo attached offline -> pick best vision-capable model that fits in RAM
        if (hasImage) {
            val visionCap = safeCaps
                .filter { it.supportsVision }
                .maxByOrNull { it.tier.ordinal }
            if (visionCap != null) {
                return ModelRoutingDecision(
                    modelFile = visionCap.file,
                    tierLabel = "${visionCap.tier.label} · Visión",
                    reason = "Foto adjunta (visión offline)",
                    supportsVision = true,
                    isSwapping = currentlyLoadedPath != null && currentlyLoadedPath != visionCap.file.absolutePath
                )
            }
        }

        // 2. Short conversational follow-up ("la opción 3 y la 4", "sí", "por qué") -> stay on warm model!
        if (loadedCap != null && isConversationalFollowUp(userText)) {
            return ModelRoutingDecision(
                modelFile = loadedCap.file,
                tierLabel = loadedCap.tier.label,
                reason = "Continuando hilo activo",
                supportsVision = loadedCap.supportsVision,
                isSwapping = false
            )
        }

        // 3. Complex / deep reasoning / coding / advice / planning -> prefer FLAGSHIP > SMART > FAST
        if (needsDeepModel(userText)) {
            val bestDeep = safeCaps.maxBy { it.tier.ordinal }
            return ModelRoutingDecision(
                modelFile = bestDeep.file,
                tierLabel = bestDeep.tier.label,
                reason = "Tarea compleja / análisis profundo",
                supportsVision = bestDeep.supportsVision,
                isSwapping = currentlyLoadedPath != null && currentlyLoadedPath != bestDeep.file.absolutePath
            )
        }

        // 4. Quick everyday chat -> prefer FAST model (or keep warm if already loaded and not flagship)
        val fastCap = safeCaps.minBy { it.tier.ordinal }
        val chosen = if (loadedCap != null && loadedCap.tier != LocalModelTier.FLAGSHIP) {
            loadedCap
        } else {
            fastCap
        }
        return ModelRoutingDecision(
            modelFile = chosen.file,
            tierLabel = chosen.tier.label,
            reason = if (chosen.tier == LocalModelTier.FAST) "Respuesta rápida" else "Modelo caliente en RAM",
            supportsVision = chosen.supportsVision,
            isSwapping = currentlyLoadedPath != null && currentlyLoadedPath != chosen.file.absolutePath
        )
    }

    private fun isConversationalFollowUp(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.length <= 55 && !DEEP_TASK_REGEX.containsMatchIn(trimmed.lowercase())) {
            return true
        }
        return FOLLOW_UP_REGEX.containsMatchIn(trimmed.lowercase())
    }

    private fun needsDeepModel(text: String): Boolean {
        if (text.length >= 160) return true
        return DEEP_TASK_REGEX.containsMatchIn(text.lowercase())
    }

    private fun getAvailableRamGb(context: Context): Float {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 2.0f
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        return memInfo.availMem.toFloat() / (1024f * 1024f * 1024f)
    }

    private val FOLLOW_UP_REGEX = Regex(
        "\\b(opci[oó]n|la \\d|el \\d|esas|esos|eso|s[ií]|aj[aá]|dale|va|claro|por qu[eé]|explica eso|cu[eé]ntame m[aá]s|sigue|contin[uú]a|y qu[eé] m[aá]s)\\b",
        RegexOption.IGNORE_CASE
    )

    private val DEEP_TASK_REGEX = Regex(
        "\\b(analiza|compara|planifica|estrategia|consejo|dilema|desahogarme|me siento|problema|c[oó]digo|programa|python|kotlin|java|sql|redacta|ensayo|resumen largo|paso a paso|pros y contras|arquitectura|explica a fondo|ens[eé]ñame)\\b",
        RegexOption.IGNORE_CASE
    )
}
