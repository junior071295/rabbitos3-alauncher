package com.rabbitos3.launcher.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AiRoutingMode(val label: String) {
    AUTO("auto"),
    CLOUD_ONLY("gemini"),
    LOCAL_ONLY("offline")
}

enum class AcceleratorMode(val label: String) {
    AUTO("auto"),
    NPU("npu"),
    GPU("gpu"),
    CPU("cpu")
}

enum class ThemePalette(val label: String) {
    DYNAMIC("adaptable"),
    COBALT("cobalt"),
    CORAL("coral"),
    SAGE("sage"),
    AMOLED("oled")
}

enum class ThemeMode(val label: String) {
    SYSTEM("sistema"),
    DARK("oscuro"),
    LIGHT("claro")
}

data class GeminiVoiceOption(
    val id: String,
    val label: String,
    val tagline: String,
    val styleHint: String
)

data class LauncherConfig(
    val geminiApiKey: String = "",
    val geminiModel: String = DEFAULT_GEMINI_MODEL,
    val enableGoogleSearch: Boolean = true,
    val routingMode: AiRoutingMode = AiRoutingMode.AUTO,
    val localModelPath: String = "",
    val acceleratorMode: AcceleratorMode = AcceleratorMode.AUTO,
    val autoPreloadLocalModel: Boolean = true,
    val autoRouteLocalModels: Boolean = true,
    val enableFreeWebForOffline: Boolean = true,
    val hfToken: String = "",
    val autoLearnOfflineKnowledge: Boolean = true,
    val studyTopics: String = "noticias recientes, tecnología e IA, ciencia y trucos útiles",
    val themePalette: ThemePalette = ThemePalette.DYNAMIC,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val autoSpeakReplies: Boolean = true,
    val useGeminiNeuralTts: Boolean = true,
    val geminiTtsModel: String = DEFAULT_GEMINI_TTS_MODEL,
    val geminiTtsVoice: String = DEFAULT_GEMINI_TTS_VOICE,
    val localTtsVoiceName: String = "",
    val ttsSpeechRate: Float = 1.0f,
    val ttsPitch: Float = 1.0f,
    val voiceLanguage: String = "auto",
    val volumeDownPtt: Boolean = true,
    val showStatusBar: Boolean = true,
    val immersiveMode: Boolean = false,
    val dockedKeepAwake: Boolean = true,
    val shakeForSettings: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val lastGeminiInteractionId: String? = null,
    val pendingOfflineSync: Boolean = false
) {
    companion object {
        const val DEFAULT_GEMINI_MODEL = "gemini-4-hydrogen"
        const val DEFAULT_GEMINI_TTS_MODEL = "gemini-3.8-flash-lite-tts"
        const val DEFAULT_GEMINI_TTS_VOICE = "Achird"

        val AVAILABLE_GEMINI_MODELS = listOf(
            "gemini-4-hydrogen" to "Rápido y equilibrado (recomendado)",
            "gemini-4-argon" to "Razonamiento profundo",
            "gemini-4-neon" to "Máxima velocidad",
            "gemini-3.5-flash-lite" to "Ultra rápido y ligero"
        )

        val AVAILABLE_GEMINI_TTS_MODELS = listOf(
            "gemini-3.8-flash-lite-tts" to "Rápida (ideal voz)",
            "gemini-3.8-flash-tts" to "Estudio (máxima naturalidad)"
        )

        val GEMINI_VOICES = listOf(
            GeminiVoiceOption("Achird", "Achird", "Amigable y cercana", "natural, warm, friendly conversational assistant"),
            GeminiVoiceOption("Puck", "Puck", "Ágil y optimista", "upbeat, natural, energetic conversational tone"),
            GeminiVoiceOption("Zephyr", "Zephyr", "Brillante y clara", "bright, crisp, expressive and natural"),
            GeminiVoiceOption("Sulafat", "Sulafat", "Cálida y serena", "warm, calm, reassuring and natural"),
            GeminiVoiceOption("Kore", "Kore", "Firme y nítida", "confident, clear, natural conversational voice"),
            GeminiVoiceOption("Charon", "Charon", "Informativa y directa", "clear, informative, steady and natural"),
            GeminiVoiceOption("Aoede", "Aoede", "Ligera y fluida", "breezy, relaxed, effortless and natural"),
            GeminiVoiceOption("Fenrir", "Fenrir", "Expresiva y dinámica", "lively, enthusiastic, human and expressive"),
            GeminiVoiceOption("Leda", "Leda", "Joven y fresca", "youthful, natural, friendly and clear"),
            GeminiVoiceOption("Algieba", "Algieba", "Suave y fluida", "smooth, calm, articulate and natural"),
            GeminiVoiceOption("Zubenelgenubi", "Zuben", "Casual y relajada", "casual, laid-back, natural friend talking"),
            GeminiVoiceOption("Vindemiatrix", "Vindemiatrix", "Gentil y empática", "gentle, empathetic, soft and natural")
        )

        fun voiceOptionFor(voiceId: String): GeminiVoiceOption =
            GEMINI_VOICES.firstOrNull { it.id.equals(voiceId, ignoreCase = true) } ?: GEMINI_VOICES.first()
    }
}

class LauncherPrefs(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("justin_assistant_prefs", Context.MODE_PRIVATE)

    private val _config = MutableStateFlow(load())
    val config: StateFlow<LauncherConfig> = _config.asStateFlow()

    private fun load(): LauncherConfig {
        val mode = runCatching {
            AiRoutingMode.valueOf(prefs.getString(KEY_ROUTING_MODE, AiRoutingMode.AUTO.name) ?: "")
        }.getOrDefault(AiRoutingMode.AUTO)

        val accelMode = runCatching {
            val saved = prefs.getString(KEY_ACCELERATOR_MODE, null)
            if (saved != null) AcceleratorMode.valueOf(saved)
            else AcceleratorMode.AUTO
        }.getOrDefault(AcceleratorMode.AUTO)

        val palette = runCatching {
            ThemePalette.valueOf(prefs.getString(KEY_THEME_PALETTE, ThemePalette.DYNAMIC.name) ?: "")
        }.getOrDefault(ThemePalette.DYNAMIC)

        val themeMode = runCatching {
            ThemeMode.valueOf(prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.name) ?: "")
        }.getOrDefault(ThemeMode.SYSTEM)

        return LauncherConfig(
            geminiApiKey = prefs.getString(KEY_GEMINI_API_KEY, "") ?: "",
            geminiModel = prefs.getString(KEY_GEMINI_MODEL, LauncherConfig.DEFAULT_GEMINI_MODEL)
                ?.takeIf { it.isNotBlank() } ?: LauncherConfig.DEFAULT_GEMINI_MODEL,
            enableGoogleSearch = prefs.getBoolean(KEY_GOOGLE_SEARCH, true),
            routingMode = mode,
            localModelPath = prefs.getString(KEY_LOCAL_MODEL_PATH, "") ?: "",
            acceleratorMode = accelMode,
            autoPreloadLocalModel = prefs.getBoolean(KEY_AUTO_PRELOAD_LOCAL, true),
            autoRouteLocalModels = prefs.getBoolean(KEY_AUTO_ROUTE_LOCAL, true),
            enableFreeWebForOffline = prefs.getBoolean(KEY_FREE_WEB_OFFLINE, true),
            hfToken = prefs.getString(KEY_HF_TOKEN, "") ?: "",
            autoLearnOfflineKnowledge = prefs.getBoolean(KEY_AUTO_LEARN, true),
            studyTopics = prefs.getString(
                KEY_STUDY_TOPICS,
                "noticias recientes, tecnología e IA, ciencia y trucos útiles"
            ) ?: "",
            themePalette = palette,
            themeMode = themeMode,
            autoSpeakReplies = prefs.getBoolean(KEY_AUTO_SPEAK, true),
            useGeminiNeuralTts = prefs.getBoolean(KEY_USE_GEMINI_TTS, true),
            geminiTtsModel = prefs.getString(KEY_GEMINI_TTS_MODEL, LauncherConfig.DEFAULT_GEMINI_TTS_MODEL)
                ?.takeIf { it.isNotBlank() } ?: LauncherConfig.DEFAULT_GEMINI_TTS_MODEL,
            geminiTtsVoice = prefs.getString(KEY_GEMINI_TTS_VOICE, LauncherConfig.DEFAULT_GEMINI_TTS_VOICE)
                ?.takeIf { it.isNotBlank() } ?: LauncherConfig.DEFAULT_GEMINI_TTS_VOICE,
            localTtsVoiceName = prefs.getString(KEY_LOCAL_TTS_VOICE, "") ?: "",
            ttsSpeechRate = prefs.getFloat(KEY_TTS_RATE, 1.0f).coerceIn(0.75f, 1.4f),
            ttsPitch = prefs.getFloat(KEY_TTS_PITCH, 1.0f).coerceIn(0.8f, 1.25f),
            voiceLanguage = prefs.getString(KEY_VOICE_LANG, "auto") ?: "auto",
            volumeDownPtt = prefs.getBoolean(KEY_VOL_DOWN_PTT, true),
            showStatusBar = prefs.getBoolean(KEY_SHOW_STATUS_BAR, true),
            immersiveMode = prefs.getBoolean(KEY_IMMERSIVE_MODE, false),
            dockedKeepAwake = prefs.getBoolean(KEY_DOCKED_KEEP_AWAKE, true),
            shakeForSettings = prefs.getBoolean(KEY_SHAKE_SETTINGS, true),
            hapticsEnabled = prefs.getBoolean(KEY_HAPTICS, true),
            lastGeminiInteractionId = prefs.getString(KEY_LAST_INTERACTION_ID, null),
            pendingOfflineSync = prefs.getBoolean(KEY_PENDING_OFFLINE_SYNC, false)
        )
    }

    fun update(transform: (LauncherConfig) -> LauncherConfig) {
        val next = transform(_config.value)
        _config.value = next
        prefs.edit()
            .putString(KEY_GEMINI_API_KEY, next.geminiApiKey)
            .putString(KEY_GEMINI_MODEL, next.geminiModel)
            .putBoolean(KEY_GOOGLE_SEARCH, next.enableGoogleSearch)
            .putString(KEY_ROUTING_MODE, next.routingMode.name)
            .putString(KEY_LOCAL_MODEL_PATH, next.localModelPath)
            .putString(KEY_ACCELERATOR_MODE, next.acceleratorMode.name)
            .putBoolean(KEY_AUTO_PRELOAD_LOCAL, next.autoPreloadLocalModel)
            .putBoolean(KEY_AUTO_ROUTE_LOCAL, next.autoRouteLocalModels)
            .putBoolean(KEY_FREE_WEB_OFFLINE, next.enableFreeWebForOffline)
            .putString(KEY_HF_TOKEN, next.hfToken)
            .putBoolean(KEY_AUTO_LEARN, next.autoLearnOfflineKnowledge)
            .putString(KEY_STUDY_TOPICS, next.studyTopics)
            .putString(KEY_THEME_PALETTE, next.themePalette.name)
            .putString(KEY_THEME_MODE, next.themeMode.name)
            .putBoolean(KEY_AUTO_SPEAK, next.autoSpeakReplies)
            .putBoolean(KEY_USE_GEMINI_TTS, next.useGeminiNeuralTts)
            .putString(KEY_GEMINI_TTS_MODEL, next.geminiTtsModel)
            .putString(KEY_GEMINI_TTS_VOICE, next.geminiTtsVoice)
            .putString(KEY_LOCAL_TTS_VOICE, next.localTtsVoiceName)
            .putFloat(KEY_TTS_RATE, next.ttsSpeechRate)
            .putFloat(KEY_TTS_PITCH, next.ttsPitch)
            .putString(KEY_VOICE_LANG, next.voiceLanguage)
            .putBoolean(KEY_VOL_DOWN_PTT, next.volumeDownPtt)
            .putBoolean(KEY_SHOW_STATUS_BAR, next.showStatusBar)
            .putBoolean(KEY_IMMERSIVE_MODE, next.immersiveMode)
            .putBoolean(KEY_DOCKED_KEEP_AWAKE, next.dockedKeepAwake)
            .putBoolean(KEY_SHAKE_SETTINGS, next.shakeForSettings)
            .putBoolean(KEY_HAPTICS, next.hapticsEnabled)
            .putString(KEY_LAST_INTERACTION_ID, next.lastGeminiInteractionId)
            .putBoolean(KEY_PENDING_OFFLINE_SYNC, next.pendingOfflineSync)
            .apply()
    }

    private companion object {
        const val KEY_GEMINI_API_KEY = "gemini_api_key"
        const val KEY_GEMINI_MODEL = "gemini_model"
        const val KEY_GOOGLE_SEARCH = "enable_google_search"
        const val KEY_ROUTING_MODE = "routing_mode"
        const val KEY_LOCAL_MODEL_PATH = "local_model_path"
        const val KEY_ACCELERATOR_MODE = "local_accelerator_mode"
        const val KEY_AUTO_PRELOAD_LOCAL = "auto_preload_local_model"
        const val KEY_AUTO_ROUTE_LOCAL = "auto_route_local_models"
        const val KEY_FREE_WEB_OFFLINE = "enable_free_web_for_offline"
        const val KEY_HF_TOKEN = "hf_token"
        const val KEY_AUTO_LEARN = "auto_learn_offline_knowledge"
        const val KEY_STUDY_TOPICS = "study_topics"
        const val KEY_THEME_PALETTE = "theme_palette"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_AUTO_SPEAK = "auto_speak_replies"
        const val KEY_USE_GEMINI_TTS = "use_gemini_neural_tts"
        const val KEY_GEMINI_TTS_MODEL = "gemini_tts_model"
        const val KEY_GEMINI_TTS_VOICE = "gemini_tts_voice"
        const val KEY_LOCAL_TTS_VOICE = "local_tts_voice_name"
        const val KEY_TTS_RATE = "tts_speech_rate"
        const val KEY_TTS_PITCH = "tts_pitch"
        const val KEY_VOICE_LANG = "voice_language"
        const val KEY_VOL_DOWN_PTT = "volume_down_ptt"
        const val KEY_SHOW_STATUS_BAR = "show_status_bar"
        const val KEY_IMMERSIVE_MODE = "immersive_mode"
        const val KEY_DOCKED_KEEP_AWAKE = "docked_keep_awake"
        const val KEY_SHAKE_SETTINGS = "shake_for_settings"
        const val KEY_HAPTICS = "haptics_enabled"
        const val KEY_LAST_INTERACTION_ID = "last_gemini_interaction_id"
        const val KEY_PENDING_OFFLINE_SYNC = "pending_offline_sync"
    }
}
