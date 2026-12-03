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
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Dock
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rabbitos3.launcher.BuildConfig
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
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RabbitSettingsOverlay(
    activity: Activity,
    snapshot: DeviceSnapshot,
    config: LauncherConfig,
    systemController: SystemController,
    onUpdateConfig: ((LauncherConfig) -> LauncherConfig) -> Unit,
    onRefreshSnapshot: () -> Unit,
    onRequestRuntimePermissions: () -> Unit,
    onReloadOs3: () -> Unit,
    onClearCache: () -> Unit,
    onResetSession: () -> Unit,
    onClose: () -> Unit
) {
    var showUrlDialog by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }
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
            // Top Rabbit Settings Header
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
                            text = "rabbit os3 launcher // ${snapshot.deviceModel.lowercase()}",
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
                            text = "os3",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = RabbitColors.TextPrimary
                        )
                    }
                }
            }

            // Scrollable Rabbit Card Deck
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

                    // Screen Timeout chips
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
                        title = "Top OS3 status strip",
                        subtitle = if (config.showStatusBar) {
                            "Swipe down on bar or tap icon for settings"
                        } else {
                            "Hidden — swipe down from top edge or shake to open settings"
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
                        title = "Media volume",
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
                        subtitle = "Subtle r1-style clicks on controls",
                        checked = config.hapticsEnabled,
                        onCheckedChange = { enabled ->
                            systemController.vibrateTick(enabled)
                            onUpdateConfig { it.copy(hapticsEnabled = enabled) }
                        },
                        icon = Icons.Rounded.Vibration
                    )
                }

                // ── OS3 & CONTROLS ──
                RabbitSectionHeader("os3 & controls")
                RabbitCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RabbitPrimaryButton(
                            text = "reload os3",
                            onClick = {
                                tick()
                                onReloadOs3()
                                onClose()
                            },
                            modifier = Modifier.weight(1f)
                        )
                        RabbitSecondaryButton(
                            text = "clear cache",
                            onClick = {
                                tick()
                                onClearCache()
                                onClose()
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    RabbitDivider()
                    RabbitToggleRow(
                        title = "Shake for settings",
                        subtitle = "Shake Pixel 4a to toggle this menu (r1 gesture)",
                        checked = config.shakeForSettings,
                        onCheckedChange = { enabled ->
                            tick()
                            onUpdateConfig { it.copy(shakeForSettings = enabled) }
                        },
                        icon = Icons.Rounded.PhoneAndroid
                    )
                    RabbitDivider()
                    RabbitToggleRow(
                        title = "Double-press Vol Down -> Settings",
                        subtitle = "Hardware shortcut to open/close settings",
                        checked = config.volumeDownQuickSettings,
                        onCheckedChange = { enabled ->
                            tick()
                            onUpdateConfig { it.copy(volumeDownQuickSettings = enabled) }
                        },
                        icon = Icons.Rounded.Refresh
                    )
                    RabbitDivider()
                    RabbitToggleRow(
                        title = "Desktop layout mode",
                        subtitle = "Use desktop Chrome User-Agent on OS3",
                        checked = config.desktopUserAgent,
                        onCheckedChange = { enabled ->
                            tick()
                            onUpdateConfig { it.copy(desktopUserAgent = enabled) }
                        },
                        icon = Icons.Rounded.DesktopWindows
                    )
                    RabbitDivider()
                    RabbitActionRow(
                        title = "OS3 endpoint",
                        subtitle = config.os3Url,
                        icon = Icons.Rounded.Link,
                        onClick = {
                            tick()
                            showUrlDialog = true
                        }
                    )
                    RabbitDivider()
                    RabbitActionRow(
                        title = "Reset OS3 session (Log out)",
                        subtitle = "Clears cookies and site storage",
                        icon = Icons.Rounded.DeleteForever,
                        danger = true,
                        onClick = {
                            tick()
                            showResetConfirm = true
                        }
                    )
                }

                // ── PIXEL 4A HARDWARE & SYSTEM ──
                RabbitSectionHeader("device & system")
                RabbitCard {
                    // Live Telemetry Panel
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

                    // Permissions summary
                    RabbitActionRow(
                        title = "Hardware permissions",
                        subtitle = buildString {
                            append("Mic: ${if (snapshot.hasMicPermission) "OK" else "NO"}")
                            append(" · Cam: ${if (snapshot.hasCameraPermission) "OK" else "NO"}")
                            append(" · BT: ${if (snapshot.hasBluetoothPermission) "OK" else "NO"}")
                            append(" · Loc: ${if (snapshot.hasLocationPermission) "OK" else "NO"}")
                        },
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
                        subtitle = if (snapshot.isDefaultLauncher) {
                            "rabbit OS3 is your active Home app"
                        } else {
                            "Set rabbit OS3 as default Home launcher"
                        },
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
                        subtitle = "System escape hatch for updates, SIM & advanced controls",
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

    if (showUrlDialog) {
        var urlInput by remember { mutableStateOf(config.os3Url) }
        AlertDialog(
            onDismissRequest = { showUrlDialog = false },
            containerColor = RabbitColors.Surface,
            titleContentColor = RabbitColors.TextPrimary,
            textContentColor = RabbitColors.TextSecondary,
            title = {
                Text(
                    text = "os3 endpoint url",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            },
            text = {
                Column {
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = RabbitColors.Orange,
                            unfocusedBorderColor = RabbitColors.BorderStrong,
                            focusedTextColor = RabbitColors.TextPrimary,
                            unfocusedTextColor = RabbitColors.TextPrimary,
                            cursorColor = RabbitColors.Orange
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "default: ${LauncherConfig.DEFAULT_OS3_URL}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = RabbitColors.TextMuted
                    )
                }
            },
            confirmButton = {
                RabbitPrimaryButton(
                    text = "save",
                    onClick = {
                        val cleaned = urlInput.trim().let {
                            if (it.startsWith("http://") || it.startsWith("https://")) it
                            else LauncherConfig.DEFAULT_OS3_URL
                        }
                        onUpdateConfig { it.copy(os3Url = cleaned) }
                        showUrlDialog = false
                    }
                )
            },
            dismissButton = {
                RabbitSecondaryButton(
                    text = "default",
                    onClick = {
                        onUpdateConfig { it.copy(os3Url = LauncherConfig.DEFAULT_OS3_URL) }
                        showUrlDialog = false
                    }
                )
            }
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = RabbitColors.Surface,
            titleContentColor = RabbitColors.TextPrimary,
            textContentColor = RabbitColors.TextSecondary,
            title = {
                Text(
                    text = "reset os3 session?",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            },
            text = {
                Text(
                    text = "This clears cookies, cache, and local web storage. You will need to sign in to rabbit OS3 again.",
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                RabbitSecondaryButton(
                    text = "reset",
                    danger = true,
                    onClick = {
                        showResetConfirm = false
                        onResetSession()
                        onClose()
                    }
                )
            },
            dismissButton = {
                RabbitSecondaryButton(
                    text = "cancel",
                    onClick = { showResetConfirm = false }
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
