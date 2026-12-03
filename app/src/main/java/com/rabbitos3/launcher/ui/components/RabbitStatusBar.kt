package com.rabbitos3.launcher.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rabbitos3.launcher.data.DeviceSnapshot
import com.rabbitos3.launcher.ui.theme.RabbitColors
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RabbitStatusBar(
    snapshot: DeviceSnapshot,
    engineBadgeText: String,
    isLocalOfflineMode: Boolean,
    isBusy: Boolean,
    memoryCount: Int,
    onCycleRoutingMode: () -> Unit,
    onOpenMemoryVault: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    var timeText by remember { mutableStateOf(formatTime()) }
    LaunchedEffect(Unit) {
        while (true) {
            timeText = formatTime()
            delay(15_000L)
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "statusPulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 600),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    val dotColor = if (isLocalOfflineMode) RabbitColors.Online else RabbitColors.Orange

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(RabbitColors.Black)
            .statusBarsPadding()
            .height(36.dp)
            .pointerInput(Unit) {
                var dragAccumulated = 0f
                detectVerticalDragGestures(
                    onDragStart = { dragAccumulated = 0f },
                    onVerticalDrag = { _, dragAmount ->
                        dragAccumulated += dragAmount
                        if (dragAccumulated > 36f) {
                            dragAccumulated = -9999f
                            onOpenSettings()
                        }
                    }
                )
            }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Left: Active AI Engine badge (tap to cycle AUTO / GEMINI / OFFLINE)
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(RabbitColors.Surface)
                .clickable(onClick = onCycleRoutingMode)
                .padding(horizontal = 7.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .alpha(if (isBusy) pulseAlpha else 1f)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = engineBadgeText.lowercase(),
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (isLocalOfflineMode) RabbitColors.Online else RabbitColors.TextPrimary
            )
        }

        // Center: crisp monospace clock
        Text(
            text = timeText,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = RabbitColors.TextSecondary
        )

        // Right: Wi-Fi, BT, Battery, Memory Vault, Settings
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            if (snapshot.isBluetoothEnabled) {
                Icon(
                    imageVector = Icons.Rounded.Bluetooth,
                    contentDescription = "Bluetooth",
                    tint = RabbitColors.TextSecondary,
                    modifier = Modifier.size(13.dp)
                )
            }

            WifiSignalBars(
                connected = snapshot.isWifiConnected,
                level = snapshot.wifiSignalLevel
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (snapshot.isCharging) {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = "Charging",
                        tint = RabbitColors.Orange,
                        modifier = Modifier.size(12.dp)
                    )
                }
                Text(
                    text = "${snapshot.batteryPercent}%",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = when {
                        snapshot.isCharging -> RabbitColors.Orange
                        snapshot.batteryPercent <= 15 -> RabbitColors.Danger
                        else -> RabbitColors.TextSecondary
                    }
                )
            }

            // Memory Vault button
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(RabbitColors.SurfaceElevated)
                    .clickable(onClick = onOpenMemoryVault)
                    .padding(horizontal = 5.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Psychology,
                    contentDescription = "Memory & Gemini Context",
                    tint = RabbitColors.TextPrimary,
                    modifier = Modifier.size(14.dp)
                )
                if (memoryCount > 0) {
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = memoryCount.toString(),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = RabbitColors.Orange
                    )
                }
            }

            // Settings button
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(RabbitColors.SurfaceElevated)
                    .clickable(onClick = onOpenSettings)
                    .padding(horizontal = 6.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = "Settings",
                    tint = RabbitColors.Orange,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun WifiSignalBars(
    connected: Boolean,
    level: Int
) {
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(1.5.dp)
    ) {
        val heights = listOf(4.dp, 6.dp, 8.dp, 10.dp)
        heights.forEachIndexed { idx, h ->
            val lit = connected && level >= idx + 1
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .height(h)
                    .clip(RoundedCornerShape(1.dp))
                    .background(
                        when {
                            lit -> RabbitColors.TextPrimary
                            connected -> RabbitColors.TextMuted
                            else -> RabbitColors.Border
                        }
                    )
            )
        }
    }
}

private fun formatTime(): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
