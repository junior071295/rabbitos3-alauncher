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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rabbitos3.launcher.data.DeviceSnapshot
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun JustinStatusBar(
    snapshot: DeviceSnapshot,
    engineBadgeText: String,
    isLocalOfflineMode: Boolean,
    isBusy: Boolean,
    totalKnowledgeCount: Int,
    onCycleRoutingMode: () -> Unit,
    onOpenMemoryVault: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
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

    val pillBg = if (isLocalOfflineMode) cs.tertiaryContainer else cs.primaryContainer
    val pillFg = if (isLocalOfflineMode) cs.onTertiaryContainer else cs.onPrimaryContainer
    val dotColor = if (isLocalOfflineMode) cs.tertiary else cs.primary

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(cs.background)
            .safeTopAndCutoutPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp)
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
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Left: Expressive Justin Mode Pill (tap to cycle AUTO / GEMINI / OFFLINE)
        Surface(
            shape = CircleShape,
            color = pillBg,
            onClick = onCycleRoutingMode
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .alpha(if (isBusy) pulseAlpha else 1f)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = "justin · $engineBadgeText",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = pillFg
                )
            }
        }

        // Right: Telemetry + Memory Vault + Settings
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = timeText,
                style = MaterialTheme.typography.labelMedium,
                color = cs.onSurfaceVariant
            )

            if (snapshot.isBluetoothEnabled) {
                Icon(
                    imageVector = Icons.Rounded.Bluetooth,
                    contentDescription = "Bluetooth",
                    tint = cs.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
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
                        tint = cs.primary,
                        modifier = Modifier.size(13.dp)
                    )
                }
                Text(
                    text = "${snapshot.batteryPercent}%",
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 11.sp,
                    color = when {
                        snapshot.isCharging -> cs.primary
                        snapshot.batteryPercent <= 15 -> cs.error
                        else -> cs.onSurfaceVariant
                    }
                )
            }

            // Memory & Offline Knowledge Vault pill
            Surface(
                shape = CircleShape,
                color = cs.surfaceContainerHigh,
                onClick = onOpenMemoryVault
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Psychology,
                        contentDescription = "Memoria y Conocimiento",
                        tint = cs.onSurface,
                        modifier = Modifier.size(15.dp)
                    )
                    if (totalKnowledgeCount > 0) {
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = totalKnowledgeCount.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Settings button
            Surface(
                shape = CircleShape,
                color = cs.surfaceContainerHigh,
                onClick = onOpenSettings
            ) {
                Box(
                    modifier = Modifier.padding(7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = "Ajustes",
                        tint = cs.primary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun WifiSignalBars(
    connected: Boolean,
    level: Int
) {
    val cs = MaterialTheme.colorScheme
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
                            lit -> cs.onSurface
                            connected -> cs.onSurfaceVariant.copy(alpha = 0.45f)
                            else -> cs.outlineVariant
                        }
                    )
            )
        }
    }
}

private fun formatTime(): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
