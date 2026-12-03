package com.rabbitos3.launcher.ui.settings

import android.app.Activity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dock
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.ViewStream
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rabbitos3.launcher.BuildConfig
import com.rabbitos3.launcher.ai.LocalEngineStatus
import com.rabbitos3.launcher.ai.ModelDownloadManager
import com.rabbitos3.launcher.ai.ModelDownloadState
import com.rabbitos3.launcher.ai.OfflineModelPreset
import com.rabbitos3.launcher.data.AiRoutingMode
import com.rabbitos3.launcher.data.DeviceSnapshot
import com.rabbitos3.launcher.data.LauncherConfig
import com.rabbitos3.launcher.data.SystemController
import com.rabbitos3.launcher.ui.components.RabbitActionRow
import com.rabbitos3.launcher.ui.components.RabbitCard
import com.rabbitos3.launcher.ui.components.RabbitDivider
import com.rabbitos3.launcher.ui.components.RabbitPrimaryButton
import com.rabbitos3.launcher.ui.components.RabbitQuickTile
import com.rabbitos3.launcher.ui.components.RabbitSecondaryButton
import com.rabbitos3.launcher.ui.components.RabbitSectionHeader
import com.rabbitos3.launcher.ui.components.RabbitSliderRow
import com.rabbitos3.launcher.ui.components.RabbitToggleRow
import com.rabbitos3.launcher.ui.theme.RabbitColors
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RabbitSettingsOverlay(
    activity: Activity,
    snapshot: DeviceSnapshot,
    config: LauncherConfig,
    localStatus: LocalEngineStatus,
    downloadState: ModelDownloadState,
    installedModels: List<File>,
    memoryCount: Int,
    systemController: SystemController,
    onUpdateConfig: ((LauncherConfig) -> LauncherConfig) -> Unit,
    onRefreshSnapshot: () -> Unit,
    onRequestRuntimePermissions: () -> Unit,
    onOpenMemoryVault: () -> Unit,
    onDownloadPreset: (OfflineModelPreset) -> Unit,
    onCancelDownload: () -> Unit,
    onImportLocalModelFile: () -> Unit,
    onSelectLocalModel: (File) -> Unit,
    onDeleteLocalModel: (File) -> Unit,
    onPreloadLocalModel: () -> Unit,
    onUnloadLocalModel: () -> Unit,
    onClearChatHistory: () -> Unit,
    onClose: () -> Unit
) {
    var showApiKeyDialog by remember { mutableStateOf(false) }
    var showHfTokenDialog by remember { mutableStateOf(false) }
    var showClearChatConfirm by remember { mutableStateOf(false) }

    var brightnessSlider by remember(snapshot.brightness) { mutableFloatStateOf(snapshot.brightness) }
    var mediaVolSlider by remember(snapshot.mediaVolume) { mutableFloatStateOf(snapshot.mediaVolume.toFloat()) }
    var voiceVolSlider by remember(snapshot.voiceVolume) { mutableFloatStateOf(snapshot.voiceVolume.toFloat()) }

    fun tick() = systemController.vibrateTick(config.hapticsEnabled)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(RabbitColors.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(RabbitColors.Orange)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "settings",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = RabbitColors.TextPrimary
                        )
                        Text(
                            text = "r1 personal ai // ${snapshot.deviceModel.lowercase()}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = RabbitColors.TextSecondary
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = RabbitColors.SurfaceElevated,
                    border = BorderStroke(1.dp, RabbitColors.BorderStrong),
                    onClick = {
                        tick()
                        onClose()
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = RabbitColors.Orange,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "back",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = RabbitColors.TextPrimary
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
            ) {
                // 4 Tactile Quick Control Tiles
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RabbitQuickTile(
                        label = "wi-fi",
                        value = if (snapshot.isWifiConnected) snapshot.wifiSsid else if (snapshot.isWifiEnabled) "on" else "off",
                        icon = Icons.Rounded.Wifi,
                        active = snapshot.isWifiConnected,
                        onClick = {
                            tick()
                            systemController.openWifiPanel(activity)
                        },
                        modifier = Modifier.weight(1f)
                    )
                    RabbitQuickTile(
                        label = "bt",
                        value = if (snapshot.isBluetoothEnabled) "on" else "off",
                        icon = Icons.Rounded.Bluetooth,
                        active = snapshot.isBluetoothEnabled,
                        onClick = {
                            tick()
                            systemController.openBluetoothSettings(activity)
                        },
                        modifier = Modifier.weight(1f)
                    )
                    RabbitQuickTile(
                        label = "sound",
                        value = if (snapshot.isMuted) "muted" else "${(snapshot.mediaVolume * 100 / snapshot.mediaMaxVolume)}%",
                        icon = if (snapshot.isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        active = !snapshot.isMuted,
                        onClick = {
                            tick()
                            systemController.toggleMute()
                            onRefreshSnapshot()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    RabbitQuickTile(
                        label = "docked",
                        value = if (config.dockedKeepAwake) "awake" else "auto",
                        icon = Icons.Rounded.Dock,
                        active = config.dockedKeepAwake,
                        onClick = {
                            tick()
                            onUpdateConfig { it.copy(dockedKeepAwake = !it.dockedKeepAwake) }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                // ── GEMINI CLOUD & ROUTING ──
                RabbitSectionHeader("gemini cloud & routing")
                RabbitCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = "AI routing mode",
                            color = RabbitColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "AUTO uses Gemini online and switches to local AI offline seamlessly.",
                            color = RabbitColors.TextSecondary,
                            fontSize = 11.sp
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AiRoutingMode.entries.forEach { mode ->
                                val selected = config.routingMode == mode
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (selected) RabbitColors.Orange else RabbitColors.SurfaceElevated,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) RabbitColors.Orange else RabbitColors.Border
                                    ),
                                    onClick = {
                                        tick()
                                        onUpdateConfig { it.copy(routingMode = mode) }
                                    }
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = mode.label,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selected) RabbitColors.Black else RabbitColors.TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    RabbitDivider()

                    RabbitActionRow(
                        title = "Gemini API Key",
                        subtitle = if (config.geminiApiKey.isNotBlank()) {
                            "Configured (${config.geminiApiKey.take(6)}••••${config.geminiApiKey.takeLast(4)})"
                        } else {
                            "Get a free key at aistudio.google.com/apikey"
                        },
                        trailingText = if (config.geminiApiKey.isNotBlank()) "READY" else "SET KEY",
                        trailingAccent = config.geminiApiKey.isBlank(),
                        icon = Icons.Rounded.Key,
                        onClick = {
                            tick()
                            showApiKeyDialog = true
                        }
                    )

                    RabbitDivider()

                    // Gemini Model Picker
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = RabbitColors.Orange,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Gemini model",
                                color = RabbitColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            LauncherConfig.AVAILABLE_GEMINI_MODELS.forEach { (modelId, _) ->
                                val selected = config.geminiModel == modelId
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (selected) RabbitColors.Orange else RabbitColors.SurfaceElevated,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) RabbitColors.Orange else RabbitColors.Border
                                    ),
                                    onClick = {
                                        tick()
                                        onUpdateConfig { it.copy(geminiModel = modelId) }
                                    }
                                ) {
                                    Text(
                                        text = modelId,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) RabbitColors.Black else RabbitColors.TextSecondary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }

                    RabbitDivider()

                    RabbitToggleRow(
                        title = "Google Search grounding",
                        subtitle = "Allow Gemini to search live web results when online",
                        checked = config.enableGoogleSearch,
                        onCheckedChange = { enabled ->
                            tick()
                            onUpdateConfig { it.copy(enableGoogleSearch = enabled) }
                        },
                        icon = Icons.Rounded.Search
                    )

                    RabbitDivider()

                    RabbitActionRow(
                        title = "Memory & Gemini Context vault",
                        subtitle = "Import Gemini Saved Info & manage local memories",
                        trailingText = "$memoryCount ITEMS",
                        trailingAccent = true,
                        icon = Icons.Rounded.Psychology,
                        onClick = {
                            tick()
                            onClose()
                            onOpenMemoryVault()
                        }
                    )
                }

                // ── OFFLINE LOCAL AI (LITERT-LM) ──
                RabbitSectionHeader("offline local ai (litert-lm)")
                RabbitCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Memory,
                                    contentDescription = null,
                                    tint = if (localStatus.isLoaded) RabbitColors.Online else RabbitColors.TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = when {
                                        localStatus.isLoading -> "Loading model..."
                                        localStatus.isLoaded -> "Loaded · ${localStatus.activeBackend}"
                                        config.localModelPath.isNotBlank() && File(config.localModelPath).exists() -> "Ready on disk (unloaded)"
                                        else -> "No offline model installed"
                                    },
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (localStatus.isLoaded) RabbitColors.Online else RabbitColors.TextPrimary
                                )
                            }
                        }

                        if (localStatus.error != null) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = localStatus.error,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = RabbitColors.Danger
                            )
                        }

                        if (config.localModelPath.isNotBlank() && File(config.localModelPath).exists()) {
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (!localStatus.isLoaded && !localStatus.isLoading) {
                                    RabbitPrimaryButton(
                                        text = "preload ram",
                                        onClick = {
                                            tick()
                                            onPreloadLocalModel()
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                } else {
                                    RabbitSecondaryButton(
                                        text = "unload ram",
                                        onClick = {
                                            tick()
                                            onUnloadLocalModel()
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        // Download progress if active
                        if (downloadState.isDownloading) {
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = downloadState.statusText,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = RabbitColors.Orange
                            )
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { downloadState.progress.coerceIn(0f, 1f) },
                                color = RabbitColors.Orange,
                                trackColor = RabbitColors.Border,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                            Spacer(Modifier.height(8.dp))
                            RabbitSecondaryButton(
                                text = "cancel download",
                                danger = true,
                                onClick = onCancelDownload,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else if (downloadState.error != null) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = downloadState.error,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = RabbitColors.Danger
                            )
                        }
                    }

                    RabbitDivider()

                    // Installed Models List
                    if (installedModels.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "installed models",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = RabbitColors.TextMuted
                            )
                            installedModels.forEach { file ->
                                val selected = config.localModelPath == file.absolutePath
                                val sizeMb = file.length() / (1024f * 1024f)
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) RabbitColors.OrangeMuted else RabbitColors.SurfaceElevated,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) RabbitColors.Orange else RabbitColors.Border
                                    ),
                                    onClick = {
                                        tick()
                                        onSelectLocalModel(file)
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = file.name,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (selected) RabbitColors.Orange else RabbitColors.TextPrimary
                                            )
                                            Text(
                                                text = String.format(Locale.US, "%.0f MB · %s", sizeMb, if (selected) "ACTIVE" else "tap to select"),
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 10.sp,
                                                color = RabbitColors.TextSecondary
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete model",
                                            tint = RabbitColors.TextSecondary,
                                            modifier = Modifier
                                                .size(20.dp)
                                                .clickable {
                                                    tick()
                                                    onDeleteLocalModel(file)
                                                }
                                        )
                                    }
                                }
                            }
                        }
                        RabbitDivider()
                    }

                    // 1-Tap Download Presets
                    ModelDownloadManager.PRESETS.forEach { preset ->
                        val alreadyExists = installedModels.any { it.name == preset.fileName }
                        RabbitActionRow(
                            title = "Download ${preset.name}",
                            subtitle = "${preset.sizeLabel} · ${preset.description}",
                            trailingText = if (alreadyExists) "INSTALLED" else "GET",
                            trailingAccent = !alreadyExists,
                            icon = Icons.Rounded.CloudDownload,
                            onClick = {
                                tick()
                                if (!downloadState.isDownloading) {
                                    onDownloadPreset(preset)
                                }
                            }
                        )
                        RabbitDivider()
                    }

                    RabbitActionRow(
                        title = "Import .litertlm file from storage",
                        subtitle = "Pick a model copied via USB or ADB",
                        icon = Icons.Rounded.FolderOpen,
                        onClick = {
                            tick()
                            onImportLocalModelFile()
                        }
                    )
                    RabbitDivider()
                    RabbitActionRow(
                        title = "Hugging Face token (optional)",
                        subtitle = if (config.hfToken.isNotBlank()) "Token saved (for gated Gemma models)" else "Only needed for gated Hugging Face repos",
                        trailingText = if (config.hfToken.isNotBlank()) "SET" else null,
                        icon = Icons.Rounded.Key,
                        onClick = {
                            tick()
                            showHfTokenDialog = true
                        }
                    )
                    RabbitDivider()
                    RabbitToggleRow(
                        title = "GPU acceleration (OpenCL)",
                        subtitle = "Auto-falls back to CPU if Pixel 4a / LineageOS lacks OpenCL",
                        checked = config.localUseGpu,
                        onCheckedChange = { enabled ->
                            tick()
                            onUpdateConfig { it.copy(localUseGpu = enabled) }
                        },
                        icon = Icons.Rounded.Memory
                    )
                }

                // ── VOICE & R1 CONTROLS ──
                RabbitSectionHeader("voice & r1 controls")
                RabbitCard {
                    RabbitToggleRow(
                        title = "Speak replies aloud (offline TTS)",
                        subtitle = "Reads Gemini & Local AI responses like a Rabbit r1",
                        checked = config.autoSpeakReplies,
                        onCheckedChange = { enabled ->
                            tick()
                            onUpdateConfig { it.copy(autoSpeakReplies = enabled) }
                        },
                        icon = Icons.Rounded.RecordVoiceOver
                    )
                    RabbitDivider()
                    RabbitToggleRow(
                        title = "Volume Down = Push-to-Talk",
                        subtitle = "Use Pixel 4a Volume Down key as physical r1 voice button",
                        checked = config.volumeDownPtt,
                        onCheckedChange = { enabled ->
                            tick()
                            onUpdateConfig { it.copy(volumeDownPtt = enabled) }
                        },
                        icon = Icons.Rounded.Mic
                    )
                    RabbitDivider()
                    RabbitToggleRow(
                        title = "Shake for settings",
                        subtitle = "Classic r1 gesture to toggle this menu",
                        checked = config.shakeForSettings,
                        onCheckedChange = { enabled ->
                            tick()
                            onUpdateConfig { it.copy(shakeForSettings = enabled) }
                        },
                        icon = Icons.Rounded.PhoneAndroid
                    )
                    RabbitDivider()

                    // Voice Language pills
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = "Voice language",
                            color = RabbitColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(Modifier.height(8.dp))
                        val langs = listOf("auto", "es-MX", "es-ES", "en-US")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            langs.forEach { lang ->
                                val selected = config.voiceLanguage == lang
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (selected) RabbitColors.Orange else RabbitColors.SurfaceElevated,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) RabbitColors.Orange else RabbitColors.Border
                                    ),
                                    onClick = {
                                        tick()
                                        onUpdateConfig { it.copy(voiceLanguage = lang) }
                                    }
                                ) {
                                    Text(
                                        text = lang,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) RabbitColors.Black else RabbitColors.TextSecondary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }

                    RabbitDivider()
                    RabbitActionRow(
                        title = "Clear conversation history",
                        subtitle = "Clears chat messages (keeps all local memories & Gemini Context)",
                        icon = Icons.Rounded.DeleteForever,
                        danger = true,
                        onClick = {
                            tick()
                            showClearChatConfirm = true
                        }
                    )
                }

                // ── NETWORK & BLUETOOTH ──
                RabbitSectionHeader("network & devices")
                RabbitCard {
                    RabbitActionRow(
                        title = "Wi-Fi",
                        subtitle = buildString {
                            append(snapshot.wifiSsid)
                            if (snapshot.isWifiConnected && snapshot.ipAddress != "--") {
                                append(" · ")
                                append(snapshot.ipAddress)
                            }
                        },
                        trailingText = if (snapshot.isWifiConnected) "CONNECTED" else "CONFIGURE",
                        trailingAccent = snapshot.isWifiConnected,
                        icon = Icons.Rounded.Wifi,
                        onClick = {
                            tick()
                            systemController.openWifiPanel(activity)
                        }
                    )
                    RabbitDivider()
                    RabbitActionRow(
                        title = "All Wi-Fi networks",
                        subtitle = "Saved networks, DNS & advanced Wi-Fi",
                        icon = Icons.Rounded.Wifi,
                        onClick = {
                            tick()
                            systemController.openFullWifiSettings(activity)
                        }
                    )
                    RabbitDivider()
                    RabbitActionRow(
                        title = "Bluetooth",
                        subtitle = when {
                            !snapshot.isBluetoothEnabled -> "Off"
                            snapshot.pairedBluetoothDevices.isNotEmpty() ->
                                "Paired: ${snapshot.pairedBluetoothDevices.joinToString(", ")}"
                            !snapshot.hasBluetoothPermission -> "Tap to manage or grant BT permission"
                            else -> "On · No paired devices"
                        },
                        trailingText = if (snapshot.isBluetoothEnabled) "ON" else "OFF",
                        trailingAccent = snapshot.isBluetoothEnabled,
                        icon = Icons.Rounded.Bluetooth,
                        onClick = {
                            tick()
                            systemController.openBluetoothSettings(activity)
                        }
                    )
                    RabbitDivider()
                    RabbitActionRow(
                        title = "Cellular & Airplane mode",
                        subtitle = if (snapshot.isAirplaneMode) "Airplane mode active" else "SIM, hotspot & network settings",
                        trailingText = if (snapshot.isAirplaneMode) "AIRPLANE" else null,
                        trailingAccent = snapshot.isAirplaneMode,
                        icon = Icons.Rounded.SignalCellularAlt,
                        onClick = {
                            tick()
                            systemController.openNetworkSettings(activity)
                        }
                    )
                }

                // ── DISPLAY ──
                RabbitSectionHeader("display")
                RabbitCard {
                    if (!snapshot.canWriteSettings) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(RabbitColors.OrangeMuted)
                                .clickable {
                                    tick()
                                    systemController.openWriteSettingsPermission(activity)
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "allow system brightness & timeout control",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = RabbitColors.Orange,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "GRANT →",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = RabbitColors.Orange
                            )
                        }
                        RabbitDivider()
                    }

                    RabbitSliderRow(
                        title = "Brightness",
                        valueLabel = "${(brightnessSlider * 100).roundToInt()}%",
                        value = brightnessSlider,
                        valueRange = 0.03f..1f,
                        onValueChange = {
                            brightnessSlider = it
                            systemController.setBrightness(activity, it)
                        },
                        icon = Icons.Rounded.Brightness6
                    )
                    RabbitDivider()
                    RabbitToggleRow(
                        title = "Auto-brightness",
                        subtitle = "Adaptive display brightness",
                        checked = snapshot.isAutoBrightness,
                        onCheckedChange = { enabled ->
                            tick()
                            if (!snapshot.canWriteSettings) {
                                systemController.openWriteSettingsPermission(activity)
                            } else {
                                systemController.setAutoBrightness(activity, enabled)
                                onRefreshSnapshot()
                            }
                        },
                        icon = Icons.Rounded.Brightness6
                    )
                    RabbitDivider()

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = "Auto-sleep timeout",
                            color = RabbitColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(Modifier.height(8.dp))
                        val timeouts = listOf(
                            30_000 to "30s",
                            60_000 to "1m",
                            120_000 to "2m",
                            300_000 to "5m",
                            600_000 to "10m",
                            1_800_000 to "30m"
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            timeouts.forEach { (ms, label) ->
                                val selected = snapshot.screenTimeoutMs == ms
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (selected) RabbitColors.Orange else RabbitColors.SurfaceElevated,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) RabbitColors.Orange else RabbitColors.Border
                                    ),
                                    onClick = {
                                        tick()
                                        if (!snapshot.canWriteSettings) {
                                            systemController.openWriteSettingsPermission(activity)
                                        } else {
                                            systemController.setScreenTimeout(ms)
                                            onRefreshSnapshot()
                                        }
                                    }
                                ) {
                                    Text(
                                        text = label,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) RabbitColors.Black else RabbitColors.TextSecondary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }

                    RabbitDivider()
                    RabbitToggleRow(
                        title = "Docked mode",
                        subtitle = "Keep OLED display awake while charging",
                        checked = config.dockedKeepAwake,
                        onCheckedChange = { enabled ->
                            tick()
                            onUpdateConfig { it.copy(dockedKeepAwake = enabled) }
                        },
                        icon = Icons.Rounded.Dock
                    )
                    RabbitDivider()
                    RabbitToggleRow(
                        title = "Immersive fullscreen",
                        subtitle = "Hide Android navigation & status bars",
                        checked = config.immersiveMode,
                        onCheckedChange = { enabled ->
                            tick()
                            onUpdateConfig { it.copy(immersiveMode = enabled) }
                        },
                        icon = Icons.Rounded.Fullscreen
                    )
                    RabbitDivider()
                    RabbitToggleRow(
                        title = "Top status strip",
                        subtitle = if (config.showStatusBar) {
                            "Swipe down or tap icon for settings"
                        } else {
                            "Hidden — swipe down from top edge or shake for settings"
                        },
                        checked = config.showStatusBar,
                        onCheckedChange = { enabled ->
                            tick()
                            onUpdateConfig { it.copy(showStatusBar = enabled) }
                        },
                        icon = Icons.Rounded.ViewStream
                    )
                }

                // ── SOUND & HAPTICS ──
                RabbitSectionHeader("sound & haptics")
                RabbitCard {
                    RabbitSliderRow(
                        title = "Media / TTS volume",
                        valueLabel = "${(mediaVolSlider / snapshot.mediaMaxVolume * 100).roundToInt()}%",
                        value = mediaVolSlider,
                        valueRange = 0f..snapshot.mediaMaxVolume.toFloat(),
                        onValueChange = {
                            mediaVolSlider = it
                            systemController.setMediaVolume(it.roundToInt())
                        },
                        icon = Icons.AutoMirrored.Rounded.VolumeUp
                    )
                    RabbitDivider()
                    RabbitSliderRow(
                        title = "Voice / call volume",
                        valueLabel = "${(voiceVolSlider / snapshot.voiceMaxVolume * 100).roundToInt()}%",
                        value = voiceVolSlider,
                        valueRange = 0f..snapshot.voiceMaxVolume.toFloat(),
                        onValueChange = {
                            voiceVolSlider = it
                            systemController.setVoiceVolume(it.roundToInt())
                        },
                        icon = Icons.Rounded.RecordVoiceOver
                    )
                    RabbitDivider()
                    RabbitToggleRow(
                        title = "Tactile haptics",
                        subtitle = "Subtle r1-style clicks on controls & PTT",
                        checked = config.hapticsEnabled,
                        onCheckedChange = { enabled ->
                            systemController.vibrateTick(enabled)
                            onUpdateConfig { it.copy(hapticsEnabled = enabled) }
                        },
                        icon = Icons.Rounded.Vibration
                    )
                }

                // ── PIXEL 4A HARDWARE & SYSTEM ──
                RabbitSectionHeader("device & system")
                RabbitCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                    ) {
                        val usedRamMb = (snapshot.totalRamMb - snapshot.freeRamMb).coerceAtLeast(0L)
                        val ramProgress = if (snapshot.totalRamMb > 0L) {
                            (usedRamMb.toFloat() / snapshot.totalRamMb.toFloat()).coerceIn(0f, 1f)
                        } else 0f

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "RAM FREE",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = RabbitColors.TextSecondary
                            )
                            Text(
                                text = "${formatGbFromMb(snapshot.freeRamMb)} / ${formatGbFromMb(snapshot.totalRamMb)}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = RabbitColors.Orange
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { ramProgress },
                            color = RabbitColors.Orange,
                            trackColor = RabbitColors.Border,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(3.dp))
                        )
                        Spacer(Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            TelemetryBadge(
                                label = "BATTERY",
                                value = "${snapshot.batteryPercent}% · ${String.format(Locale.US, "%.1f°C", snapshot.batteryTempC)}"
                            )
                            TelemetryBadge(
                                label = "STORAGE FREE",
                                value = "${String.format(Locale.US, "%.1f", snapshot.freeStorageGb)} / ${String.format(Locale.US, "%.0f", snapshot.totalStorageGb)} GB"
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "${snapshot.deviceModel} · ${snapshot.androidVersion} · v${BuildConfig.VERSION_NAME}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = RabbitColors.TextMuted
                        )
                    }

                    RabbitDivider()

                    RabbitActionRow(
                        title = "Hardware permissions",
                        subtitle = "Mic: ${if (snapshot.hasMicPermission) "OK" else "NO"} · Cam: ${if (snapshot.hasCameraPermission) "OK" else "NO"} · BT: ${if (snapshot.hasBluetoothPermission) "OK" else "NO"}",
                        trailingText = if (snapshot.hasMicPermission && snapshot.hasCameraPermission) "READY" else "GRANT",
                        trailingAccent = !(snapshot.hasMicPermission && snapshot.hasCameraPermission),
                        icon = Icons.Rounded.Security,
                        onClick = {
                            tick()
                            onRequestRuntimePermissions()
                        }
                    )
                    RabbitDivider()
                    RabbitActionRow(
                        title = "Default Home launcher",
                        subtitle = if (snapshot.isDefaultLauncher) "Active Home app" else "Set as default Home launcher",
                        trailingText = if (snapshot.isDefaultLauncher) "ACTIVE" else "SET",
                        trailingAccent = !snapshot.isDefaultLauncher,
                        icon = Icons.Rounded.Home,
                        onClick = {
                            tick()
                            systemController.openHomeSettings(activity)
                        }
                    )
                    RabbitDivider()
                    RabbitActionRow(
                        title = "Android / LineageOS settings",
                        subtitle = "System escape hatch for updates, SIM & voice packs",
                        icon = Icons.Rounded.Settings,
                        onClick = {
                            tick()
                            systemController.openSystemSettings(activity)
                        }
                    )
                }

                Spacer(Modifier.height(28.dp))
            }
        }
    }

    if (showApiKeyDialog) {
        var keyDraft by remember { mutableStateOf(config.geminiApiKey) }
        AlertDialog(
            onDismissRequest = { showApiKeyDialog = false },
            containerColor = RabbitColors.Surface,
            titleContentColor = RabbitColors.TextPrimary,
            textContentColor = RabbitColors.TextSecondary,
            title = {
                Text(
                    text = "gemini api key",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            },
            text = {
                Column {
                    Text(
                        text = "Stored locally on your Pixel 4a only. Get one free at aistudio.google.com/apikey",
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = keyDraft,
                        onValueChange = { keyDraft = it },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        placeholder = { Text("AIza...", fontFamily = FontFamily.Monospace) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = RabbitColors.Orange,
                            unfocusedBorderColor = RabbitColors.BorderStrong,
                            focusedTextColor = RabbitColors.TextPrimary,
                            unfocusedTextColor = RabbitColors.TextPrimary,
                            cursorColor = RabbitColors.Orange
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                RabbitPrimaryButton(
                    text = "save",
                    onClick = {
                        onUpdateConfig { it.copy(geminiApiKey = keyDraft.trim()) }
                        showApiKeyDialog = false
                    }
                )
            },
            dismissButton = {
                RabbitSecondaryButton(
                    text = "cancel",
                    onClick = { showApiKeyDialog = false }
                )
            }
        )
    }

    if (showHfTokenDialog) {
        var tokenDraft by remember { mutableStateOf(config.hfToken) }
        AlertDialog(
            onDismissRequest = { showHfTokenDialog = false },
            containerColor = RabbitColors.Surface,
            titleContentColor = RabbitColors.TextPrimary,
            textContentColor = RabbitColors.TextSecondary,
            title = {
                Text(
                    text = "hugging face token",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            },
            text = {
                Column {
                    Text(
                        text = "Optional. Only needed for gated Gemma downloads (Qwen3 0.6B needs no token).",
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = tokenDraft,
                        onValueChange = { tokenDraft = it },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        placeholder = { Text("hf_...", fontFamily = FontFamily.Monospace) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = RabbitColors.Orange,
                            unfocusedBorderColor = RabbitColors.BorderStrong,
                            focusedTextColor = RabbitColors.TextPrimary,
                            unfocusedTextColor = RabbitColors.TextPrimary,
                            cursorColor = RabbitColors.Orange
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                RabbitPrimaryButton(
                    text = "save",
                    onClick = {
                        onUpdateConfig { it.copy(hfToken = tokenDraft.trim()) }
                        showHfTokenDialog = false
                    }
                )
            },
            dismissButton = {
                RabbitSecondaryButton(
                    text = "cancel",
                    onClick = { showHfTokenDialog = false }
                )
            }
        )
    }

    if (showClearChatConfirm) {
        AlertDialog(
            onDismissRequest = { showClearChatConfirm = false },
            containerColor = RabbitColors.Surface,
            titleContentColor = RabbitColors.TextPrimary,
            textContentColor = RabbitColors.TextSecondary,
            title = {
                Text(
                    text = "clear conversation?",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            },
            text = {
                Text(
                    text = "Clears the chat feed and resets the server thread. Your Local Memory Vault and Gemini Context remain untouched.",
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                RabbitSecondaryButton(
                    text = "clear",
                    danger = true,
                    onClick = {
                        showClearChatConfirm = false
                        onClearChatHistory()
                        onClose()
                    }
                )
            },
            dismissButton = {
                RabbitSecondaryButton(
                    text = "cancel",
                    onClick = { showClearChatConfirm = false }
                )
            }
        )
    }
}

@Composable
private fun TelemetryBadge(label: String, value: String) {
    Column {
        Text(
            text = label,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            color = RabbitColors.TextMuted
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = RabbitColors.TextPrimary
        )
    }
}

private fun formatGbFromMb(mb: Long): String =
    String.format(Locale.US, "%.1f GB", mb / 1024f)
