package com.rabbitos3.launcher.ui.settings

import android.app.Activity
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dock
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.ViewStream
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rabbitos3.launcher.BuildConfig
import com.rabbitos3.launcher.ai.HardwareProfile
import com.rabbitos3.launcher.ai.LocalEngineStatus
import com.rabbitos3.launcher.ai.LocalVoiceInfo
import com.rabbitos3.launcher.ai.ModelDownloadManager
import com.rabbitos3.launcher.ai.ModelDownloadState
import com.rabbitos3.launcher.ai.OfflineModelPreset
import com.rabbitos3.launcher.ai.VoiceState
import com.rabbitos3.launcher.data.AcceleratorMode
import com.rabbitos3.launcher.data.AiRoutingMode
import com.rabbitos3.launcher.data.DeviceSnapshot
import com.rabbitos3.launcher.data.LauncherConfig
import com.rabbitos3.launcher.data.SystemController
import com.rabbitos3.launcher.data.ThemeMode
import com.rabbitos3.launcher.data.ThemePalette
import com.rabbitos3.launcher.ui.components.ExpressiveActionRow
import com.rabbitos3.launcher.ui.components.ExpressiveCard
import com.rabbitos3.launcher.ui.components.ExpressiveDivider
import com.rabbitos3.launcher.ui.components.ExpressivePrimaryButton
import com.rabbitos3.launcher.ui.components.ExpressiveQuickTile
import com.rabbitos3.launcher.ui.components.ExpressiveSectionHeader
import com.rabbitos3.launcher.ui.components.ExpressiveSliderRow
import com.rabbitos3.launcher.ui.components.ExpressiveToggleRow
import com.rabbitos3.launcher.ui.components.ExpressiveTonalButton
import com.rabbitos3.launcher.ui.components.safeBottomAndCutoutPadding
import com.rabbitos3.launcher.ui.components.safeTopAndCutoutPadding
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JustinSettingsOverlay(
    activity: Activity,
    snapshot: DeviceSnapshot,
    config: LauncherConfig,
    hardwareProfile: HardwareProfile,
    voiceState: VoiceState,
    availableLocalVoices: List<LocalVoiceInfo>,
    localStatus: LocalEngineStatus,
    downloadState: ModelDownloadState,
    installedModels: List<File>,
    memoryCount: Int,
    knowledgeCount: Int,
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
    onPreviewVoice: (forceLocal: Boolean) -> Unit,
    onStopVoicePreview: () -> Unit,
    onClearChatHistory: () -> Unit,
    onClose: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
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
            .background(cs.background)
            .safeTopAndCutoutPadding()
            .safeBottomAndCutoutPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Material 3 Expressive Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Ajustes",
                        style = MaterialTheme.typography.headlineSmall,
                        color = cs.onBackground
                    )
                    Text(
                        text = "Justin · ${snapshot.deviceModel}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontSize = 12.sp,
                        color = cs.onSurfaceVariant
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = cs.surfaceContainerHigh,
                    onClick = {
                        tick()
                        onClose()
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Cerrar",
                            tint = cs.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Volver",
                            style = MaterialTheme.typography.labelLarge,
                            color = cs.onSurface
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
                // 4 Material 3 Expressive Quick Control Tiles
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ExpressiveQuickTile(
                        label = "Wi-Fi",
                        value = if (snapshot.isWifiConnected) snapshot.wifiSsid else if (snapshot.isWifiEnabled) "On" else "Off",
                        icon = Icons.Rounded.Wifi,
                        active = snapshot.isWifiConnected,
                        onClick = {
                            tick()
                            systemController.openWifiPanel(activity)
                        },
                        modifier = Modifier.weight(1f)
                    )
                    ExpressiveQuickTile(
                        label = "BT",
                        value = if (snapshot.isBluetoothEnabled) "On" else "Off",
                        icon = Icons.Rounded.Bluetooth,
                        active = snapshot.isBluetoothEnabled,
                        onClick = {
                            tick()
                            systemController.openBluetoothSettings(activity)
                        },
                        modifier = Modifier.weight(1f)
                    )
                    ExpressiveQuickTile(
                        label = "Audio",
                        value = if (snapshot.isMuted) "Mute" else "${(snapshot.mediaVolume * 100 / snapshot.mediaMaxVolume)}%",
                        icon = if (snapshot.isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        active = !snapshot.isMuted,
                        onClick = {
                            tick()
                            systemController.toggleMute()
                            onRefreshSnapshot()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    ExpressiveQuickTile(
                        label = "Docked",
                        value = if (config.dockedKeepAwake) "Activo" else "Auto",
                        icon = Icons.Rounded.Dock,
                        active = config.dockedKeepAwake,
                        onClick = {
                            tick()
                            onUpdateConfig { it.copy(dockedKeepAwake = !it.dockedKeepAwake) }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                // ── APARIENCIA Y TEMA ADAPTABLE ──
                ExpressiveSectionHeader("Apariencia y Material 3 Expressive")
                ExpressiveCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Palette,
                                contentDescription = null,
                                tint = cs.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "Paleta de colores",
                                style = MaterialTheme.typography.titleMedium,
                                color = cs.onSurface
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Adaptable usa los colores dinámicos de tu fondo (Material You).",
                            style = MaterialTheme.typography.bodyMedium,
                            fontSize = 12.sp,
                            color = cs.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ThemePalette.entries.forEach { pal ->
                                val selected = config.themePalette == pal
                                Surface(
                                    shape = CircleShape,
                                    color = if (selected) cs.primary else cs.surfaceContainerHigh,
                                    onClick = {
                                        tick()
                                        onUpdateConfig { it.copy(themePalette = pal) }
                                    }
                                ) {
                                    Text(
                                        text = pal.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) cs.onPrimary else cs.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ThemeMode.entries.forEach { mode ->
                                val selected = config.themeMode == mode
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    shape = CircleShape,
                                    color = if (selected) cs.secondaryContainer else cs.surfaceContainerHigh,
                                    onClick = {
                                        tick()
                                        onUpdateConfig { it.copy(themeMode = mode) }
                                    }
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = mode.label,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (selected) cs.onSecondaryContainer else cs.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // ── GEMINI CLOUD & APRENDIZAJE ──
                ExpressiveSectionHeader("Gemini Cloud y aprendizaje")
                ExpressiveCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp)
                    ) {
                        Text(
                            text = "Modo de motor IA",
                            style = MaterialTheme.typography.titleMedium,
                            color = cs.onSurface
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "AUTO usa Gemini online y cambia solo al modelo local cuando no hay red.",
                            style = MaterialTheme.typography.bodyMedium,
                            fontSize = 12.sp,
                            color = cs.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AiRoutingMode.entries.forEach { mode ->
                                val selected = config.routingMode == mode
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    shape = CircleShape,
                                    color = if (selected) cs.primary else cs.surfaceContainerHigh,
                                    onClick = {
                                        tick()
                                        onUpdateConfig { it.copy(routingMode = mode) }
                                    }
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(vertical = 9.dp)
                                    ) {
                                        Text(
                                            text = mode.label.uppercase(),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selected) cs.onPrimary else cs.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    ExpressiveDivider()

                    ExpressiveActionRow(
                        title = "Gemini API Key",
                        subtitle = if (config.geminiApiKey.isNotBlank()) {
                            "Configurada (${config.geminiApiKey.take(6)}••••${config.geminiApiKey.takeLast(4)})"
                        } else {
                            "Gratis en aistudio.google.com/apikey"
                        },
                        trailingText = if (config.geminiApiKey.isNotBlank()) "LISTA" else "AGREGAR",
                        trailingAccent = config.geminiApiKey.isBlank(),
                        icon = Icons.Rounded.Key,
                        onClick = {
                            tick()
                            showApiKeyDialog = true
                        }
                    )

                    ExpressiveDivider()

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = cs.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Modelo Gemini",
                                style = MaterialTheme.typography.titleMedium,
                                color = cs.onSurface
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LauncherConfig.AVAILABLE_GEMINI_MODELS.forEach { (modelId, _) ->
                                val selected = config.geminiModel == modelId
                                Surface(
                                    shape = CircleShape,
                                    color = if (selected) cs.primaryContainer else cs.surfaceContainerHigh,
                                    onClick = {
                                        tick()
                                        onUpdateConfig { it.copy(geminiModel = modelId) }
                                    }
                                ) {
                                    Text(
                                        text = modelId,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }
                    }

                    ExpressiveDivider()

                    ExpressiveToggleRow(
                        title = "Google Search en vivo",
                        subtitle = "Permite a Gemini consultar información reciente en la web",
                        checked = config.enableGoogleSearch,
                        onCheckedChange = { enabled ->
                            tick()
                            onUpdateConfig { it.copy(enableGoogleSearch = enabled) }
                        },
                        icon = Icons.Rounded.Search
                    )

                    ExpressiveDivider()

                    ExpressiveToggleRow(
                        title = "Auto-aprender para offline",
                        subtitle = "Mientras está online, Justin guarda datos generales útiles para su IA local",
                        checked = config.autoLearnOfflineKnowledge,
                        onCheckedChange = { enabled ->
                            tick()
                            onUpdateConfig { it.copy(autoLearnOfflineKnowledge = enabled) }
                        },
                        icon = Icons.Rounded.AutoStories
                    )

                    ExpressiveDivider()

                    ExpressiveActionRow(
                        title = "Memoria y Conocimiento Offline",
                        subtitle = "$memoryCount memorias · $knowledgeCount notas aprendidas · Contexto Gemini",
                        trailingText = "ABRIR",
                        trailingAccent = true,
                        icon = Icons.Rounded.Psychology,
                        onClick = {
                            tick()
                            onClose()
                            onOpenMemoryVault()
                        }
                    )
                }

                // ── IA OFFLINE LOCAL (LITERT-LM) ──
                ExpressiveSectionHeader("IA Offline y aceleración por hardware")
                ExpressiveCard {
                    // Hardware Auto-Profiler diagnostics card
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Memory,
                                contentDescription = null,
                                tint = if (localStatus.isLoaded) cs.tertiary else cs.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when {
                                        localStatus.isLoading -> "Cargando modelo en RAM..."
                                        localStatus.isLoaded -> "Activo · ${localStatus.activeBackend}" +
                                            if (localStatus.loadTimeMs > 0L) " (${String.format(Locale.US, "%.1fs", localStatus.loadTimeMs / 1000f)})" else ""
                                        config.localModelPath.isNotBlank() && File(config.localModelPath).exists() -> "Listo en disco (RAM libre)"
                                        else -> "Sin modelo offline descargado"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (localStatus.isLoaded) cs.tertiary else cs.onSurface
                                )
                                Text(
                                    text = "${hardwareProfile.socModel} · ${String.format(Locale.US, "%.1f", hardwareProfile.totalRamGb)} GB RAM · ${hardwareProfile.cpuCores} núcleos",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            HardwareBadgePill(
                                text = if (hardwareProfile.canAttemptNpu) hardwareProfile.npuVendor.displayName else "NPU: No soportada",
                                active = hardwareProfile.canAttemptNpu
                            )
                            HardwareBadgePill(
                                text = if (hardwareProfile.hasOpenClGpu) "GPU OpenCL" else "GPU: Sin OpenCL",
                                active = hardwareProfile.hasOpenClGpu
                            )
                            HardwareBadgePill(
                                text = hardwareProfile.modelTier.label,
                                active = true
                            )
                        }

                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = hardwareProfile.recommendationSummary,
                            style = MaterialTheme.typography.bodyMedium,
                            fontSize = 12.sp,
                            color = cs.onSurfaceVariant
                        )

                        if (localStatus.error != null) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = localStatus.error,
                                style = MaterialTheme.typography.bodyMedium,
                                fontSize = 12.sp,
                                color = cs.error
                            )
                        }

                        if (config.localModelPath.isNotBlank() && File(config.localModelPath).exists()) {
                            Spacer(Modifier.height(12.dp))
                            if (!localStatus.isLoaded && !localStatus.isLoading) {
                                ExpressivePrimaryButton(
                                    text = "Precargar en RAM",
                                    onClick = {
                                        tick()
                                        onPreloadLocalModel()
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                ExpressiveTonalButton(
                                    text = "Liberar RAM",
                                    onClick = {
                                        tick()
                                        onUnloadLocalModel()
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }

                        if (downloadState.isDownloading) {
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = downloadState.statusText,
                                style = MaterialTheme.typography.labelMedium,
                                color = cs.primary
                            )
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { downloadState.progress.coerceIn(0f, 1f) },
                                color = cs.primary,
                                trackColor = cs.surfaceContainerHighest,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(CircleShape)
                            )
                            Spacer(Modifier.height(10.dp))
                            ExpressiveTonalButton(
                                text = "Cancelar descarga",
                                danger = true,
                                onClick = onCancelDownload,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else if (downloadState.error != null) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = downloadState.error,
                                style = MaterialTheme.typography.bodyMedium,
                                fontSize = 12.sp,
                                color = cs.error
                            )
                        }
                    }

                    ExpressiveDivider()

                    // Adaptive Hardware Accelerator selector (AUTO / NPU / GPU / CPU)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp)
                    ) {
                        Text(
                            text = "Acelerador de IA local",
                            style = MaterialTheme.typography.titleMedium,
                            color = cs.onSurface
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "AUTO usa la mejor cascada para tu equipo: ${hardwareProfile.bestAcceleratorLabel}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontSize = 12.sp,
                            color = cs.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AcceleratorMode.entries.forEach { accel ->
                                val selected = config.acceleratorMode == accel
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    shape = CircleShape,
                                    color = if (selected) cs.primary else cs.surfaceContainerHigh,
                                    onClick = {
                                        tick()
                                        onUpdateConfig { it.copy(acceleratorMode = accel) }
                                    }
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(vertical = 9.dp)
                                    ) {
                                        Text(
                                            text = accel.label.uppercase(),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selected) cs.onPrimary else cs.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    ExpressiveDivider()

                    ExpressiveToggleRow(
                        title = "Precarga inteligente offline",
                        subtitle = "Mantiene el modelo local caliente en RAM al perder red o usar modo OFFLINE",
                        checked = config.autoPreloadLocalModel,
                        onCheckedChange = { enabled ->
                            tick()
                            onUpdateConfig { it.copy(autoPreloadLocalModel = enabled) }
                        },
                        icon = Icons.Rounded.Speed
                    )

                    ExpressiveDivider()

                    ExpressiveToggleRow(
                        title = "Router automático multi-modelo",
                        subtitle = "Si descargas varios modelos, Justin elige el mejor según la tarea, fotos y RAM libre",
                        checked = config.autoRouteLocalModels,
                        onCheckedChange = { enabled ->
                            tick()
                            onUpdateConfig { it.copy(autoRouteLocalModels = enabled) }
                        },
                        icon = Icons.Rounded.AutoAwesome
                    )

                    ExpressiveDivider()

                    ExpressiveToggleRow(
                        title = "Internet gratis para IA local",
                        subtitle = "Permite a los modelos offline buscar en la web (clima, noticias, Wikipedia) cuando hay Wi-Fi, sin API key",
                        checked = config.enableFreeWebForOffline,
                        onCheckedChange = { enabled ->
                            tick()
                            onUpdateConfig { it.copy(enableFreeWebForOffline = enabled) }
                        },
                        icon = Icons.Rounded.Search
                    )

                    ExpressiveDivider()

                    if (installedModels.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (config.autoRouteLocalModels && installedModels.size > 1) {
                                    "Modelos instalados (${installedModels.size} · selección automática activa)"
                                } else {
                                    "Modelos instalados"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = cs.onSurfaceVariant
                            )
                            installedModels.forEach { file ->
                                val selected = config.localModelPath == file.absolutePath
                                val sizeMb = file.length() / (1024f * 1024f)
                                val cap = remember(file.absolutePath) {
                                    com.rabbitos3.launcher.ai.LocalModelRouter.classify(file)
                                }
                                val tierText = buildString {
                                    append(cap.tier.label)
                                    if (cap.supportsVision) append(" · Visión")
                                }
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = if (selected) cs.primaryContainer else cs.surfaceContainerHigh,
                                    onClick = {
                                        tick()
                                        onSelectLocalModel(file)
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = file.name,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = if (selected) cs.onPrimaryContainer else cs.onSurface
                                            )
                                            Text(
                                                text = String.format(
                                                    Locale.US,
                                                    "%.0f MB · %s · %s",
                                                    sizeMb,
                                                    tierText,
                                                    if (selected) "PRINCIPAL" else "listo para router"
                                                ),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (selected) cs.onPrimaryContainer.copy(alpha = 0.75f) else cs.onSurfaceVariant
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Eliminar modelo",
                                            tint = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant,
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
                        ExpressiveDivider()
                    }

                    val adaptedPresets = remember(hardwareProfile) {
                        ModelDownloadManager.presetsForHardware(hardwareProfile)
                    }
                    adaptedPresets.forEach { preset ->
                        val alreadyExists = installedModels.any { it.name == preset.fileName }
                        val isRecommended = preset.id == hardwareProfile.recommendedPresetId
                        val titlePrefix = if (isRecommended) "★ " else ""
                        ExpressiveActionRow(
                            title = "$titlePrefix${preset.name}",
                            subtitle = buildString {
                                if (isRecommended) append("RECOMENDADO · ")
                                append("${preset.sizeLabel} · ${preset.hardwareBadge} · ${preset.description}")
                            },
                            trailingText = if (alreadyExists) "LISTO" else "BAJAR",
                            trailingAccent = !alreadyExists,
                            icon = Icons.Rounded.CloudDownload,
                            onClick = {
                                tick()
                                if (!downloadState.isDownloading) {
                                    onDownloadPreset(preset)
                                }
                            }
                        )
                        ExpressiveDivider()
                    }

                    ExpressiveActionRow(
                        title = "Importar archivo .litertlm",
                        subtitle = "Selecciona un modelo copiado por USB o ADB",
                        icon = Icons.Rounded.FolderOpen,
                        onClick = {
                            tick()
                            onImportLocalModelFile()
                        }
                    )
                    ExpressiveDivider()
                    ExpressiveActionRow(
                        title = "Token Hugging Face (opcional)",
                        subtitle = if (config.hfToken.isNotBlank()) "Guardado (para repos privados)" else "Solo necesario para modelos privados",
                        trailingText = if (config.hfToken.isNotBlank()) "LISTO" else null,
                        icon = Icons.Rounded.Key,
                        onClick = {
                            tick()
                            showHfTokenDialog = true
                        }
                    )
                }

                // ── VOZ Y CONTROLES FÍSICOS ──
                ExpressiveSectionHeader("Voces de Justin y controles físicos")
                ExpressiveCard {
                    ExpressiveToggleRow(
                        title = "Leer respuestas en voz alta",
                        subtitle = "Justin habla sus respuestas con voz natural o local offline",
                        checked = config.autoSpeakReplies,
                        onCheckedChange = { enabled ->
                            tick()
                            onUpdateConfig { it.copy(autoSpeakReplies = enabled) }
                        },
                        icon = Icons.Rounded.RecordVoiceOver
                    )
                    ExpressiveDivider()
                    ExpressiveToggleRow(
                        title = "Voz Neural Gemini 3.8 (online)",
                        subtitle = "Voces humanas ultra-naturales al estar online · cambia sola a voz local si estás offline",
                        checked = config.useGeminiNeuralTts,
                        onCheckedChange = { enabled ->
                            tick()
                            onUpdateConfig { it.copy(useGeminiNeuralTts = enabled) }
                        },
                        icon = Icons.Rounded.GraphicEq
                    )

                    if (config.useGeminiNeuralTts) {
                        ExpressiveDivider()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Voces naturales Gemini 3.8",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = cs.onSurface
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = if (voiceState.isSpeaking || voiceState.isSynthesizingNeural) {
                                        cs.errorContainer
                                    } else {
                                        cs.primaryContainer
                                    },
                                    onClick = {
                                        tick()
                                        if (voiceState.isSpeaking || voiceState.isSynthesizingNeural) {
                                            onStopVoicePreview()
                                        } else {
                                            onPreviewVoice(false)
                                        }
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = if (voiceState.isSpeaking || voiceState.isSynthesizingNeural) {
                                                Icons.Rounded.Stop
                                            } else {
                                                Icons.Rounded.PlayArrow
                                            },
                                            contentDescription = null,
                                            tint = if (voiceState.isSpeaking || voiceState.isSynthesizingNeural) {
                                                cs.onErrorContainer
                                            } else {
                                                cs.onPrimaryContainer
                                            },
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = when {
                                                voiceState.isSynthesizingNeural -> "Generando..."
                                                voiceState.isSpeaking -> "Detener"
                                                else -> "Probar voz"
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (voiceState.isSpeaking || voiceState.isSynthesizingNeural) {
                                                cs.onErrorContainer
                                            } else {
                                                cs.onPrimaryContainer
                                            }
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (config.geminiApiKey.isBlank()) {
                                    "Agrega tu Gemini API Key arriba para escuchar estas voces."
                                } else {
                                    val chosen = LauncherConfig.voiceOptionFor(config.geminiTtsVoice)
                                    "Activa: ${chosen.label} (${chosen.tagline})"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                fontSize = 12.sp,
                                color = cs.onSurfaceVariant
                            )

                            Spacer(Modifier.height(10.dp))
                            // TTS Model tier toggle (Flash-Lite vs Flash Studio)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                LauncherConfig.AVAILABLE_GEMINI_TTS_MODELS.forEach { (modelId, label) ->
                                    val selected = config.geminiTtsModel == modelId
                                    Surface(
                                        modifier = Modifier.weight(1f),
                                        shape = CircleShape,
                                        color = if (selected) cs.secondaryContainer else cs.surfaceContainerHigh,
                                        onClick = {
                                            tick()
                                            onUpdateConfig { it.copy(geminiTtsModel = modelId) }
                                        }
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                        ) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (selected) cs.onSecondaryContainer else cs.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(12.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                LauncherConfig.GEMINI_VOICES.forEach { voice ->
                                    val selected = config.geminiTtsVoice.equals(voice.id, ignoreCase = true)
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = if (selected) cs.primary else cs.surfaceContainerHigh,
                                        onClick = {
                                            tick()
                                            onUpdateConfig { it.copy(geminiTtsVoice = voice.id) }
                                        }
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                        ) {
                                            Text(
                                                text = voice.label,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (selected) cs.onPrimary else cs.onSurface
                                            )
                                            Text(
                                                text = voice.tagline,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontSize = 10.sp,
                                                color = if (selected) cs.onPrimary.copy(alpha = 0.82f) else cs.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    ExpressiveDivider()

                    // Local Android Offline Voices section
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Voz offline local (Android TTS)",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = cs.onSurface
                                )
                                Text(
                                    text = "Se usa automáticamente sin internet (${availableLocalVoices.size} voces detectadas)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontSize = 12.sp,
                                    color = cs.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                shape = CircleShape,
                                color = cs.surfaceContainerHigh,
                                onClick = {
                                    tick()
                                    if (voiceState.isSpeaking) onStopVoicePreview()
                                    else onPreviewVoice(true)
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (voiceState.isSpeaking) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        tint = cs.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "Probar",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = cs.onSurface
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val isAutoLocal = config.localTtsVoiceName.isBlank()
                            Surface(
                                shape = CircleShape,
                                color = if (isAutoLocal) cs.tertiary else cs.surfaceContainerHigh,
                                onClick = {
                                    tick()
                                    onUpdateConfig { it.copy(localTtsVoiceName = "") }
                                }
                            ) {
                                Text(
                                    text = "Auto (mejor local)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isAutoLocal) cs.onTertiary else cs.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }

                            availableLocalVoices.take(10).forEach { localVoice ->
                                val selected = config.localTtsVoiceName == localVoice.name
                                Surface(
                                    shape = CircleShape,
                                    color = if (selected) cs.tertiary else cs.surfaceContainerHigh,
                                    onClick = {
                                        tick()
                                        onUpdateConfig { it.copy(localTtsVoiceName = localVoice.name) }
                                    }
                                ) {
                                    Text(
                                        text = localVoice.displayLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (selected) cs.onTertiary else cs.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }
                    }

                    ExpressiveDivider()

                    var speechRateSlider by remember(config.ttsSpeechRate) { mutableFloatStateOf(config.ttsSpeechRate) }
                    ExpressiveSliderRow(
                        title = "Velocidad de voz",
                        valueLabel = String.format(Locale.US, "%.2fx", speechRateSlider),
                        value = speechRateSlider,
                        valueRange = 0.75f..1.40f,
                        onValueChange = { next ->
                            speechRateSlider = next
                            onUpdateConfig { it.copy(ttsSpeechRate = next) }
                        },
                        icon = Icons.Rounded.Speed
                    )

                    ExpressiveDivider()

                    var speechPitchSlider by remember(config.ttsPitch) { mutableFloatStateOf(config.ttsPitch) }
                    ExpressiveSliderRow(
                        title = "Tono (voz offline)",
                        valueLabel = String.format(Locale.US, "%.2f", speechPitchSlider),
                        value = speechPitchSlider,
                        valueRange = 0.80f..1.25f,
                        onValueChange = { next ->
                            speechPitchSlider = next
                            onUpdateConfig { it.copy(ttsPitch = next) }
                        },
                        icon = Icons.Rounded.Tune
                    )

                    ExpressiveDivider()

                    ExpressiveActionRow(
                        title = "Paquetes de voz offline de Android",
                        subtitle = "Instala voces HD offline adicionales (Google Speech / Sherpa / RHVoice)",
                        icon = Icons.Rounded.RecordVoiceOver,
                        onClick = {
                            tick()
                            systemController.openTtsSettings(activity)
                        }
                    )

                    ExpressiveDivider()
                    ExpressiveToggleRow(
                        title = "Volumen Abajo = Push-to-Talk",
                        subtitle = "Usa la tecla física para hablar con Justin",
                        checked = config.volumeDownPtt,
                        onCheckedChange = { enabled ->
                            tick()
                            onUpdateConfig { it.copy(volumeDownPtt = enabled) }
                        },
                        icon = Icons.Rounded.Mic
                    )
                    ExpressiveDivider()
                    ExpressiveToggleRow(
                        title = "Agitar para Ajustes",
                        subtitle = "Agita el equipo para abrir o cerrar este menú",
                        checked = config.shakeForSettings,
                        onCheckedChange = { enabled ->
                            tick()
                            onUpdateConfig { it.copy(shakeForSettings = enabled) }
                        },
                        icon = Icons.Rounded.PhoneAndroid
                    )
                    ExpressiveDivider()

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp)
                    ) {
                        Text(
                            text = "Idioma de voz",
                            style = MaterialTheme.typography.titleMedium,
                            color = cs.onSurface
                        )
                        Spacer(Modifier.height(10.dp))
                        val langs = listOf("auto", "es-MX", "es-ES", "en-US")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            langs.forEach { lang ->
                                val selected = config.voiceLanguage == lang
                                Surface(
                                    shape = CircleShape,
                                    color = if (selected) cs.primary else cs.surfaceContainerHigh,
                                    onClick = {
                                        tick()
                                        onUpdateConfig { it.copy(voiceLanguage = lang) }
                                    }
                                ) {
                                    Text(
                                        text = lang,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) cs.onPrimary else cs.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }
                    }

                    ExpressiveDivider()
                    ExpressiveActionRow(
                        title = "Limpiar historial de chat",
                        subtitle = "Borra mensajes (conserva memorias y conocimiento offline)",
                        icon = Icons.Rounded.DeleteForever,
                        danger = true,
                        onClick = {
                            tick()
                            showClearChatConfirm = true
                        }
                    )
                }

                // ── RED Y DISPOSITIVOS ──
                ExpressiveSectionHeader("Red y dispositivos")
                ExpressiveCard {
                    ExpressiveActionRow(
                        title = "Wi-Fi",
                        subtitle = buildString {
                            append(snapshot.wifiSsid)
                            if (snapshot.isWifiConnected && snapshot.ipAddress != "--") {
                                append(" · ")
                                append(snapshot.ipAddress)
                            }
                        },
                        trailingText = if (snapshot.isWifiConnected) "ACTIVO" else "CONECTAR",
                        trailingAccent = snapshot.isWifiConnected,
                        icon = Icons.Rounded.Wifi,
                        onClick = {
                            tick()
                            systemController.openWifiPanel(activity)
                        }
                    )
                    ExpressiveDivider()
                    ExpressiveActionRow(
                        title = "Todas las redes Wi-Fi",
                        subtitle = "Redes guardadas, DNS y ajustes avanzados",
                        icon = Icons.Rounded.Wifi,
                        onClick = {
                            tick()
                            systemController.openFullWifiSettings(activity)
                        }
                    )
                    ExpressiveDivider()
                    ExpressiveActionRow(
                        title = "Bluetooth",
                        subtitle = when {
                            !snapshot.isBluetoothEnabled -> "Desactivado"
                            snapshot.pairedBluetoothDevices.isNotEmpty() ->
                                "Vinculados: ${snapshot.pairedBluetoothDevices.joinToString(", ")}"
                            !snapshot.hasBluetoothPermission -> "Toca para gestionar o dar permiso BT"
                            else -> "Activado · Sin dispositivos"
                        },
                        trailingText = if (snapshot.isBluetoothEnabled) "ON" else "OFF",
                        trailingAccent = snapshot.isBluetoothEnabled,
                        icon = Icons.Rounded.Bluetooth,
                        onClick = {
                            tick()
                            systemController.openBluetoothSettings(activity)
                        }
                    )
                    ExpressiveDivider()
                    ExpressiveActionRow(
                        title = "Red móvil y Modo Avión",
                        subtitle = if (snapshot.isAirplaneMode) "Modo avión activo" else "SIM, zona Wi-Fi y red",
                        trailingText = if (snapshot.isAirplaneMode) "AVIÓN" else null,
                        trailingAccent = snapshot.isAirplaneMode,
                        icon = Icons.Rounded.SignalCellularAlt,
                        onClick = {
                            tick()
                            systemController.openNetworkSettings(activity)
                        }
                    )
                }

                // ── PANTALLA Y SONIDO ──
                ExpressiveSectionHeader("Pantalla y sonido")
                ExpressiveCard {
                    if (!snapshot.canWriteSettings) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(cs.primaryContainer.copy(alpha = 0.65f))
                                .clickable {
                                    tick()
                                    systemController.openWriteSettingsPermission(activity)
                                }
                                .padding(horizontal = 18.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Permite modificar brillo y suspensión del sistema",
                                style = MaterialTheme.typography.labelLarge,
                                color = cs.onPrimaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "DAR PERMISO →",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = cs.primary
                            )
                        }
                        ExpressiveDivider()
                    }

                    ExpressiveSliderRow(
                        title = "Brillo",
                        valueLabel = "${(brightnessSlider * 100).roundToInt()}%",
                        value = brightnessSlider,
                        valueRange = 0.03f..1f,
                        onValueChange = {
                            brightnessSlider = it
                            systemController.setBrightness(activity, it)
                        },
                        icon = Icons.Rounded.Brightness6
                    )
                    ExpressiveDivider()
                    ExpressiveToggleRow(
                        title = "Brillo automático",
                        subtitle = "Ajuste adaptativo de pantalla",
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
                    ExpressiveDivider()

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp)
                    ) {
                        Text(
                            text = "Tiempo de suspensión",
                            style = MaterialTheme.typography.titleMedium,
                            color = cs.onSurface
                        )
                        Spacer(Modifier.height(10.dp))
                        val timeouts = listOf(
                            30_000 to "30s",
                            60_000 to "1m",
                            120_000 to "2m",
                            300_000 to "5m",
                            600_000 to "10m",
                            1_800_000 to "30m"
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            timeouts.forEach { (ms, label) ->
                                val selected = snapshot.screenTimeoutMs == ms
                                Surface(
                                    shape = CircleShape,
                                    color = if (selected) cs.primary else cs.surfaceContainerHigh,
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
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) cs.onPrimary else cs.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }
                    }

                    ExpressiveDivider()
                    ExpressiveToggleRow(
                        title = "Modo Docked",
                        subtitle = "Mantener pantalla encendida al cargar",
                        checked = config.dockedKeepAwake,
                        onCheckedChange = { enabled ->
                            tick()
                            onUpdateConfig { it.copy(dockedKeepAwake = enabled) }
                        },
                        icon = Icons.Rounded.Dock
                    )
                    ExpressiveDivider()
                    ExpressiveToggleRow(
                        title = "Pantalla inmersiva",
                        subtitle = "Oculta barras de Android respetando el cutout de la cámara",
                        checked = config.immersiveMode,
                        onCheckedChange = { enabled ->
                            tick()
                            onUpdateConfig { it.copy(immersiveMode = enabled) }
                        },
                        icon = Icons.Rounded.Fullscreen
                    )
                    ExpressiveDivider()
                    ExpressiveToggleRow(
                        title = "Barra superior de Justin",
                        subtitle = "Desliza desde arriba o agita para abrir Ajustes si la ocultas",
                        checked = config.showStatusBar,
                        onCheckedChange = { enabled ->
                            tick()
                            onUpdateConfig { it.copy(showStatusBar = enabled) }
                        },
                        icon = Icons.Rounded.ViewStream
                    )
                    ExpressiveDivider()
                    ExpressiveSliderRow(
                        title = "Volumen multimedia / TTS",
                        valueLabel = "${(mediaVolSlider / snapshot.mediaMaxVolume * 100).roundToInt()}%",
                        value = mediaVolSlider,
                        valueRange = 0f..snapshot.mediaMaxVolume.toFloat(),
                        onValueChange = {
                            mediaVolSlider = it
                            systemController.setMediaVolume(it.roundToInt())
                        },
                        icon = Icons.AutoMirrored.Rounded.VolumeUp
                    )
                    ExpressiveDivider()
                    ExpressiveSliderRow(
                        title = "Volumen de voz",
                        valueLabel = "${(voiceVolSlider / snapshot.voiceMaxVolume * 100).roundToInt()}%",
                        value = voiceVolSlider,
                        valueRange = 0f..snapshot.voiceMaxVolume.toFloat(),
                        onValueChange = {
                            voiceVolSlider = it
                            systemController.setVoiceVolume(it.roundToInt())
                        },
                        icon = Icons.Rounded.RecordVoiceOver
                    )
                    ExpressiveDivider()
                    ExpressiveToggleRow(
                        title = "Vibración táctil",
                        subtitle = "Respuesta háptica sutil al tocar controles",
                        checked = config.hapticsEnabled,
                        onCheckedChange = { enabled ->
                            systemController.vibrateTick(enabled)
                            onUpdateConfig { it.copy(hapticsEnabled = enabled) }
                        },
                        icon = Icons.Rounded.Vibration
                    )
                }

                // ── DISPOSITIVO Y SISTEMA ──
                ExpressiveSectionHeader("Dispositivo y sistema")
                ExpressiveCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp)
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
                                text = "RAM libre",
                                style = MaterialTheme.typography.labelLarge,
                                color = cs.onSurfaceVariant
                            )
                            Text(
                                text = "${formatGbFromMb(snapshot.freeRamMb)} / ${formatGbFromMb(snapshot.totalRamMb)}",
                                style = MaterialTheme.typography.labelLarge,
                                color = cs.primary
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { ramProgress },
                            color = cs.primary,
                            trackColor = cs.surfaceContainerHighest,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                        )
                        Spacer(Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            TelemetryStat(
                                label = "Batería",
                                value = "${snapshot.batteryPercent}% · ${String.format(Locale.US, "%.1f°C", snapshot.batteryTempC)}"
                            )
                            TelemetryStat(
                                label = "Espacio libre",
                                value = "${String.format(Locale.US, "%.1f", snapshot.freeStorageGb)} / ${String.format(Locale.US, "%.0f", snapshot.totalStorageGb)} GB"
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "${snapshot.deviceModel} · ${snapshot.androidVersion} · Justin v${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant
                        )
                    }

                    ExpressiveDivider()
                    ExpressiveActionRow(
                        title = "Permisos de hardware",
                        subtitle = "Mic: ${if (snapshot.hasMicPermission) "OK" else "NO"} · Cam: ${if (snapshot.hasCameraPermission) "OK" else "NO"} · BT: ${if (snapshot.hasBluetoothPermission) "OK" else "NO"}",
                        trailingText = if (snapshot.hasMicPermission && snapshot.hasCameraPermission) "OK" else "DAR",
                        trailingAccent = !(snapshot.hasMicPermission && snapshot.hasCameraPermission),
                        icon = Icons.Rounded.Security,
                        onClick = {
                            tick()
                            onRequestRuntimePermissions()
                        }
                    )
                    ExpressiveDivider()
                    ExpressiveActionRow(
                        title = "Launcher predeterminado",
                        subtitle = if (snapshot.isDefaultLauncher) "Justin es tu pantalla de inicio activa" else "Establecer Justin como Home",
                        trailingText = if (snapshot.isDefaultLauncher) "ACTIVO" else "FIJAR",
                        trailingAccent = !snapshot.isDefaultLauncher,
                        icon = Icons.Rounded.Home,
                        onClick = {
                            tick()
                            systemController.openHomeSettings(activity)
                        }
                    )
                    ExpressiveDivider()
                    ExpressiveActionRow(
                        title = "Ajustes de Android / LineageOS",
                        subtitle = "Acceso completo al sistema, SIM y paquetes de voz",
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
            title = { Text("Gemini API Key", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column {
                    Text(
                        text = "Se guarda solo en tu Pixel 4a. Consíguela gratis en aistudio.google.com/apikey",
                        style = MaterialTheme.typography.bodyMedium,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = keyDraft,
                        onValueChange = { keyDraft = it },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        placeholder = { Text("AIza...") },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                ExpressivePrimaryButton(
                    text = "Guardar",
                    onClick = {
                        onUpdateConfig { it.copy(geminiApiKey = keyDraft.trim()) }
                        showApiKeyDialog = false
                    }
                )
            },
            dismissButton = {
                ExpressiveTonalButton(
                    text = "Cancelar",
                    onClick = { showApiKeyDialog = false }
                )
            }
        )
    }

    if (showHfTokenDialog) {
        var tokenDraft by remember { mutableStateOf(config.hfToken) }
        AlertDialog(
            onDismissRequest = { showHfTokenDialog = false },
            title = { Text("Token de Hugging Face", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column {
                    Text(
                        text = "Opcional. Solo necesario para modelos Gemma privados (Qwen3 0.6B no requiere token).",
                        style = MaterialTheme.typography.bodyMedium,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = tokenDraft,
                        onValueChange = { tokenDraft = it },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        placeholder = { Text("hf_...") },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                ExpressivePrimaryButton(
                    text = "Guardar",
                    onClick = {
                        onUpdateConfig { it.copy(hfToken = tokenDraft.trim()) }
                        showHfTokenDialog = false
                    }
                )
            },
            dismissButton = {
                ExpressiveTonalButton(
                    text = "Cancelar",
                    onClick = { showHfTokenDialog = false }
                )
            }
        )
    }

    if (showClearChatConfirm) {
        AlertDialog(
            onDismissRequest = { showClearChatConfirm = false },
            title = { Text("¿Limpiar historial?", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    text = "Borra la conversación visible. Tus memorias personales, contexto de Gemini y conocimiento offline permanecen intactos.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                ExpressiveTonalButton(
                    text = "Limpiar",
                    danger = true,
                    onClick = {
                        showClearChatConfirm = false
                        onClearChatHistory()
                        onClose()
                    }
                )
            },
            dismissButton = {
                ExpressiveTonalButton(
                    text = "Cancelar",
                    onClick = { showClearChatConfirm = false }
                )
            }
        )
    }
}

@Composable
private fun HardwareBadgePill(text: String, active: Boolean) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = if (active) cs.tertiaryContainer else cs.surfaceContainerHigh
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            color = if (active) cs.onTertiaryContainer else cs.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun TelemetryStat(label: String, value: String) {
    val cs = MaterialTheme.colorScheme
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = cs.onSurfaceVariant
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontSize = 13.sp,
            color = cs.onSurface
        )
    }
}

private fun formatGbFromMb(mb: Long): String =
    String.format(Locale.US, "%.1f GB", mb / 1024f)
