package com.rabbitos3.launcher.data

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import java.net.Inet4Address
import java.net.NetworkInterface
import kotlin.math.roundToInt

data class DeviceSnapshot(
    val isWifiEnabled: Boolean = false,
    val isWifiConnected: Boolean = false,
    val hasInternet: Boolean = false,
    val wifiSsid: String = "disconnected",
    val wifiSignalLevel: Int = 0, // 0..4
    val ipAddress: String = "--",
    val isBluetoothEnabled: Boolean = false,
    val pairedBluetoothDevices: List<String> = emptyList(),
    val isAirplaneMode: Boolean = false,
    val batteryPercent: Int = 100,
    val isCharging: Boolean = false,
    val batteryTempC: Float = 0f,
    val brightness: Float = 0.5f,
    val isAutoBrightness: Boolean = false,
    val screenTimeoutMs: Int = 60_000,
    val mediaVolume: Int = 5,
    val mediaMaxVolume: Int = 15,
    val voiceVolume: Int = 4,
    val voiceMaxVolume: Int = 7,
    val isMuted: Boolean = false,
    val freeRamMb: Long = 0L,
    val totalRamMb: Long = 0L,
    val freeStorageGb: Float = 0f,
    val totalStorageGb: Float = 0f,
    val deviceModel: String = Build.MODEL ?: "Android",
    val androidVersion: String = Build.VERSION.RELEASE ?: "",
    val isDefaultLauncher: Boolean = false,
    val hasMicPermission: Boolean = false,
    val hasCameraPermission: Boolean = false,
    val hasLocationPermission: Boolean = false,
    val hasBluetoothPermission: Boolean = false,
    val canWriteSettings: Boolean = false
)

class SystemController(private val context: Context) {

    private val wifiManager: WifiManager? =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val connectivityManager: ConnectivityManager? =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val audioManager: AudioManager? =
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val bluetoothManager: BluetoothManager? =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val activityManager: ActivityManager? =
        context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager

    @SuppressLint("MissingPermission")
    fun captureSnapshot(): DeviceSnapshot {
        val hasLocation = hasPermission(Manifest.permission.ACCESS_FINE_LOCATION) ||
            hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
        val hasMic = hasPermission(Manifest.permission.RECORD_AUDIO)
        val hasCamera = hasPermission(Manifest.permission.CAMERA)
        val hasBt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            hasPermission(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            true
        }
        val canWrite = Settings.System.canWrite(context)

        // Network & Wi-Fi
        val activeNetwork = connectivityManager?.activeNetwork
        val caps = connectivityManager?.getNetworkCapabilities(activeNetwork)
        val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val wifiTransport = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val wifiEnabled = runCatching { wifiManager?.isWifiEnabled == true }.getOrDefault(false)

        var ssid = if (wifiTransport) "wi-fi connected" else if (wifiEnabled) "not connected" else "off"
        var signalLevel = 0
        val wm = wifiManager
        if (wifiTransport && wm != null) {
            runCatching {
                @Suppress("DEPRECATION")
                val info = wm.connectionInfo
                if (info != null) {
                    val rawSsid = info.ssid?.trim('"')
                    if (!rawSsid.isNullOrBlank() && rawSsid != "<unknown ssid>") {
                        ssid = rawSsid
                    }
                    signalLevel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        wm.calculateSignalLevel(info.rssi)
                            .coerceIn(0, 4)
                    } else {
                        @Suppress("DEPRECATION")
                        WifiManager.calculateSignalLevel(info.rssi, 5).coerceIn(0, 4)
                    }
                }
            }
        }

        // Bluetooth
        val btAdapter = bluetoothManager?.adapter
        val btEnabled = runCatching { btAdapter?.isEnabled == true }.getOrDefault(false)
        val pairedDevices = if (btEnabled && hasBt) {
            runCatching {
                btAdapter?.bondedDevices
                    ?.mapNotNull { it.name?.takeIf(String::isNotBlank) }
                    ?.sorted()
                    ?.take(6)
                    ?: emptyList()
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        // Airplane mode
        val airplaneMode = Settings.Global.getInt(
            context.contentResolver,
            Settings.Global.AIRPLANE_MODE_ON,
            0
        ) == 1

        // Battery
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPercent = if (level >= 0 && scale > 0) ((level * 100f) / scale).roundToInt() else 100
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val batteryTempC = tempTenths / 10f

        // Display
        val rawBrightness = Settings.System.getInt(
            context.contentResolver,
            Settings.System.SCREEN_BRIGHTNESS,
            128
        )
        val brightness = (rawBrightness / 255f).coerceIn(0.02f, 1f)
        val isAutoBrightness = Settings.System.getInt(
            context.contentResolver,
            Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        ) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        val screenTimeout = Settings.System.getInt(
            context.contentResolver,
            Settings.System.SCREEN_OFF_TIMEOUT,
            60_000
        )

        // Audio
        val mediaVol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
        val mediaMax = (audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)
        val voiceVol = audioManager?.getStreamVolume(AudioManager.STREAM_VOICE_CALL) ?: 0
        val voiceMax = (audioManager?.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL) ?: 7).coerceAtLeast(1)
        val isMuted = mediaVol == 0

        // RAM & Storage
        val memInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memInfo)
        val freeRamMb = memInfo.availMem / (1024L * 1024L)
        val totalRamMb = memInfo.totalMem / (1024L * 1024L)

        val statFs = StatFs(Environment.getDataDirectory().path)
        val totalStorageGb = (statFs.blockCountLong * statFs.blockSizeLong) / (1024f * 1024f * 1024f)
        val freeStorageGb = (statFs.availableBlocksLong * statFs.blockSizeLong) / (1024f * 1024f * 1024f)

        return DeviceSnapshot(
            isWifiEnabled = wifiEnabled,
            isWifiConnected = wifiTransport,
            hasInternet = hasInternet,
            wifiSsid = ssid,
            wifiSignalLevel = signalLevel,
            ipAddress = getLocalIpAddress() ?: "--",
            isBluetoothEnabled = btEnabled,
            pairedBluetoothDevices = pairedDevices,
            isAirplaneMode = airplaneMode,
            batteryPercent = batteryPercent,
            isCharging = isCharging,
            batteryTempC = batteryTempC,
            brightness = brightness,
            isAutoBrightness = isAutoBrightness,
            screenTimeoutMs = screenTimeout,
            mediaVolume = mediaVol,
            mediaMaxVolume = mediaMax,
            voiceVolume = voiceVol,
            voiceMaxVolume = voiceMax,
            isMuted = isMuted,
            freeRamMb = freeRamMb,
            totalRamMb = totalRamMb,
            freeStorageGb = freeStorageGb,
            totalStorageGb = totalStorageGb,
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            isDefaultLauncher = isDefaultHomeLauncher(),
            hasMicPermission = hasMic,
            hasCameraPermission = hasCamera,
            hasLocationPermission = hasLocation,
            hasBluetoothPermission = hasBt,
            canWriteSettings = canWrite
        )
    }

    fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun isDefaultHomeLauncher(): Boolean {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        return resolved?.activityInfo?.packageName == context.packageName
    }

    private fun getLocalIpAddress(): String? = runCatching {
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
        for (intf in interfaces) {
            if (!intf.isUp || intf.isLoopback) continue
            for (addr in intf.inetAddresses) {
                if (!addr.isLoopbackAddress && addr is Inet4Address) {
                    return addr.hostAddress
                }
            }
        }
        null
    }.getOrNull()

    fun setBrightness(activity: Activity, fraction: Float) {
        val clamped = fraction.coerceIn(0.02f, 1f)
        // Always update window brightness immediately for responsive preview
        val lp = activity.window.attributes
        lp.screenBrightness = clamped
        activity.window.attributes = lp

        if (Settings.System.canWrite(context)) {
            runCatching {
                Settings.System.putInt(
                    context.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                )
                Settings.System.putInt(
                    context.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS,
                    (clamped * 255f).roundToInt().coerceIn(5, 255)
                )
            }
        }
    }

    fun setAutoBrightness(activity: Activity, enabled: Boolean) {
        if (!Settings.System.canWrite(context)) return
        runCatching {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                if (enabled) {
                    Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                } else {
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                }
            )
            if (enabled) {
                val lp = activity.window.attributes
                lp.screenBrightness = -1f
                activity.window.attributes = lp
            }
        }
    }

    fun setScreenTimeout(timeoutMs: Int) {
        if (!Settings.System.canWrite(context)) return
        runCatching {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_OFF_TIMEOUT,
                timeoutMs
            )
        }
    }

    fun setMediaVolume(level: Int) {
        val max = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15
        audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, level.coerceIn(0, max), 0)
    }

    fun setVoiceVolume(level: Int) {
        val max = audioManager?.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL) ?: 7
        audioManager?.setStreamVolume(AudioManager.STREAM_VOICE_CALL, level.coerceIn(0, max), 0)
    }

    private var lastNonZeroMediaVolume = 7

    fun toggleMute() {
        val current = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
        if (current > 0) {
            lastNonZeroMediaVolume = current
            setMediaVolume(0)
        } else {
            val max = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15
            setMediaVolume(lastNonZeroMediaVolume.coerceIn(1, max))
        }
    }

    fun vibrateTick(enabled: Boolean) {
        if (!enabled) return
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vibrator?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
        }
    }

    fun openWifiPanel(activity: Activity) {
        val intent = Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
        if (intent.resolveActivity(context.packageManager) != null) {
            activity.startActivity(intent)
        } else {
            openFullWifiSettings(activity)
        }
    }

    fun openFullWifiSettings(activity: Activity) {
        safeStartActivity(activity, Intent(Settings.ACTION_WIFI_SETTINGS))
    }

    fun openBluetoothSettings(activity: Activity) {
        safeStartActivity(activity, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
    }

    fun openNetworkSettings(activity: Activity) {
        safeStartActivity(activity, Intent(Settings.ACTION_WIRELESS_SETTINGS))
    }

    fun openWriteSettingsPermission(activity: Activity) {
        val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        safeStartActivity(activity, intent)
    }

    fun openHomeSettings(activity: Activity) {
        safeStartActivity(activity, Intent(Settings.ACTION_HOME_SETTINGS))
    }

    fun openSystemSettings(activity: Activity) {
        safeStartActivity(activity, Intent(Settings.ACTION_SETTINGS))
    }

    fun openTtsSettings(activity: Activity) {
        val ttsIntent = Intent("com.android.settings.TTS_SETTINGS")
        if (ttsIntent.resolveActivity(context.packageManager) != null) {
            safeStartActivity(activity, ttsIntent)
        } else {
            safeStartActivity(activity, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
    }

    fun openAppDetails(activity: Activity) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        safeStartActivity(activity, intent)
    }

    private fun safeStartActivity(activity: Activity, intent: Intent) {
        runCatching {
            activity.startActivity(intent)
        }
    }
}
