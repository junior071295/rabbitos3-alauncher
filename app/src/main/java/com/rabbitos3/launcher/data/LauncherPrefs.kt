package com.rabbitos3.launcher.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LauncherConfig(
    val os3Url: String = DEFAULT_OS3_URL,
    val showStatusBar: Boolean = true,
    val immersiveMode: Boolean = true,
    val dockedKeepAwake: Boolean = true,
    val shakeForSettings: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val desktopUserAgent: Boolean = false,
    val volumeDownQuickSettings: Boolean = false
) {
    companion object {
        const val DEFAULT_OS3_URL = "https://os3.rabbit.tech"
    }
}

class LauncherPrefs(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("rabbit_os3_launcher_prefs", Context.MODE_PRIVATE)

    private val _config = MutableStateFlow(load())
    val config: StateFlow<LauncherConfig> = _config.asStateFlow()

    private fun load(): LauncherConfig = LauncherConfig(
        os3Url = prefs.getString(KEY_OS3_URL, LauncherConfig.DEFAULT_OS3_URL)
            ?.takeIf { it.isNotBlank() } ?: LauncherConfig.DEFAULT_OS3_URL,
        showStatusBar = prefs.getBoolean(KEY_SHOW_STATUS_BAR, true),
        immersiveMode = prefs.getBoolean(KEY_IMMERSIVE_MODE, true),
        dockedKeepAwake = prefs.getBoolean(KEY_DOCKED_KEEP_AWAKE, true),
        shakeForSettings = prefs.getBoolean(KEY_SHAKE_SETTINGS, true),
        hapticsEnabled = prefs.getBoolean(KEY_HAPTICS, true),
        desktopUserAgent = prefs.getBoolean(KEY_DESKTOP_UA, false),
        volumeDownQuickSettings = prefs.getBoolean(KEY_VOL_DOWN_SETTINGS, false)
    )

    fun update(transform: (LauncherConfig) -> LauncherConfig) {
        val next = transform(_config.value)
        _config.value = next
        prefs.edit()
            .putString(KEY_OS3_URL, next.os3Url)
            .putBoolean(KEY_SHOW_STATUS_BAR, next.showStatusBar)
            .putBoolean(KEY_IMMERSIVE_MODE, next.immersiveMode)
            .putBoolean(KEY_DOCKED_KEEP_AWAKE, next.dockedKeepAwake)
            .putBoolean(KEY_SHAKE_SETTINGS, next.shakeForSettings)
            .putBoolean(KEY_HAPTICS, next.hapticsEnabled)
            .putBoolean(KEY_DESKTOP_UA, next.desktopUserAgent)
            .putBoolean(KEY_VOL_DOWN_SETTINGS, next.volumeDownQuickSettings)
            .apply()
    }

    private companion object {
        const val KEY_OS3_URL = "os3_url"
        const val KEY_SHOW_STATUS_BAR = "show_status_bar"
        const val KEY_IMMERSIVE_MODE = "immersive_mode"
        const val KEY_DOCKED_KEEP_AWAKE = "docked_keep_awake"
        const val KEY_SHAKE_SETTINGS = "shake_for_settings"
        const val KEY_HAPTICS = "haptics_enabled"
        const val KEY_DESKTOP_UA = "desktop_user_agent"
        const val KEY_VOL_DOWN_SETTINGS = "volume_down_quick_settings"
    }
}
