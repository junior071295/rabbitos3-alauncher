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

data class LauncherConfig(
    val geminiApiKey: String = "",
    val geminiModel: String = DEFAULT_GEMINI_MODEL,
    val enableGoogleSearch: Boolean = true,
    val routingMode: AiRoutingMode = AiRoutingMode.AUTO,
    val localModelPath: String = "",
    val localUseGpu: Boolean = false,
    val hfToken: String = "",
    val autoLearnOfflineKnowledge: Boolean = true,
    val studyTopics: String = "noticias recientes, tecnología e IA, ciencia y trucos útiles",
    val themePalette: ThemePalette = ThemePalette.DYNAMIC,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val autoSpeakReplies: Boolean = true,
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
        val AVAILABLE_GEMINI_MODELS = listOf(
            "gemini-4-hydrogen" to "Fast & balanced (recommended)",
            "gemini-4-argon" to "Deep frontier reasoning",
            "gemini-4-neon" to "Frontier speed",
            "gemini-3.5-flash-lite" to "Ultra-fast & low cost"
        )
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
            localUseGpu = prefs.getBoolean(KEY_LOCAL_USE_GPU, false),
            hfToken = prefs.getString(KEY_HF_TOKEN, "") ?: "",
            autoLearnOfflineKnowledge = prefs.getBoolean(KEY_AUTO_LEARN, true),
            studyTopics = prefs.getString(
                KEY_STUDY_TOPICS,
                "noticias recientes, tecnología e IA, ciencia y trucos útiles"
            ) ?: "",
            themePalette = palette,
            themeMode = themeMode,
            autoSpeakReplies = prefs.getBoolean(KEY_AUTO_SPEAK, true),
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
            .putBoolean(KEY_LOCAL_USE_GPU, next.localUseGpu)
            .putString(KEY_HF_TOKEN, next.hfToken)
            .putBoolean(KEY_AUTO_LEARN, next.autoLearnOfflineKnowledge)
            .putString(KEY_STUDY_TOPICS, next.studyTopics)
            .putString(KEY_THEME_PALETTE, next.themePalette.name)
            .putString(KEY_THEME_MODE, next.themeMode.name)
            .putBoolean(KEY_AUTO_SPEAK, next.autoSpeakReplies)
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
        const val KEY_LOCAL_USE_GPU = "local_use_gpu"
        const val KEY_HF_TOKEN = "hf_token"
        const val KEY_AUTO_LEARN = "auto_learn_offline_knowledge"
        const val KEY_STUDY_TOPICS = "study_topics"
        const val KEY_THEME_PALETTE = "theme_palette"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_AUTO_SPEAK = "auto_speak_replies"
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
