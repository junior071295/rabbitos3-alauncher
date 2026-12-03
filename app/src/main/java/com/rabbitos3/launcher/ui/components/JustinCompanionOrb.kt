package com.rabbitos3.launcher.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class CompanionMood {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING
}

/**
 * Justin's signature Material 3 Expressive animated organic scalloped companion orb.
 * Adapts smoothly to the active Material You / modern color scheme and reacts live to voice & AI state.
 */
@Composable
fun JustinCompanionOrb(
    mood: CompanionMood,
    isLocalOffline: Boolean,
    rmsLevel: Float = 0f,
    size: Dp = 76.dp,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val targetFill = when {
        mood == CompanionMood.LISTENING -> cs.primary
        isLocalOffline -> cs.tertiaryContainer
        else -> cs.primaryContainer
    }
    val targetAccent = when {
        mood == CompanionMood.LISTENING -> cs.onPrimary
        isLocalOffline -> cs.onTertiaryContainer
        else -> cs.onPrimaryContainer
    }
    val targetGlow = if (isLocalOffline) cs.tertiary else cs.primary

    val fillColor by animateColorAsState(
        targetValue = targetFill,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "orbFill"
    )
    val faceColor by animateColorAsState(
        targetValue = targetAccent,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "orbFace"
    )
    val glowColor by animateColorAsState(
        targetValue = targetGlow,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "orbGlow"
    )

    val transition = rememberInfiniteTransition(label = "justinOrb")
    val slowRotate by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 16_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "slowRotate"
    )
    val fastSpin by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "fastSpin"
    )
    val breath by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2_400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breath"
    )
    val cadence by transition.animateFloat(
        initialValue = 0.2f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 420),
            repeatMode = RepeatMode.Reverse
        ),
        label = "cadence"
    )

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        val baseRadius = minOf(w, h) * 0.38f

        // Outer reactive halo
        when (mood) {
            CompanionMood.LISTENING -> {
                val boost = baseRadius * (0.16f + rmsLevel * 0.30f)
                drawCircle(
                    color = glowColor.copy(alpha = 0.22f),
                    radius = baseRadius + boost,
                    center = Offset(cx, cy)
                )
                drawCircle(
                    color = glowColor.copy(alpha = 0.65f),
                    radius = baseRadius + boost * 0.45f,
                    center = Offset(cx, cy),
                    style = Stroke(width = 2.5f)
                )
            }
            CompanionMood.THINKING -> {
                for (i in 0 until 4) {
                    val a = fastSpin + (i * (PI / 2)).toFloat()
                    val ox = cx + cos(a) * (baseRadius * 1.18f)
                    val oy = cy + sin(a) * (baseRadius * 1.18f)
                    drawCircle(
                        color = glowColor.copy(alpha = 0.85f),
                        radius = 3.5f,
                        center = Offset(ox, oy)
                    )
                }
            }
            CompanionMood.SPEAKING -> {
                drawCircle(
                    color = glowColor.copy(alpha = 0.16f + cadence * 0.12f),
                    radius = baseRadius * (1.12f + cadence * 0.08f),
                    center = Offset(cx, cy)
                )
            }
            CompanionMood.IDLE -> {
                drawCircle(
                    color = glowColor.copy(alpha = 0.08f + breath * 0.06f),
                    radius = baseRadius * (1.08f + breath * 0.05f),
                    center = Offset(cx, cy)
                )
            }
        }

        // Material 3 Expressive 8-lobe organic scalloped body
        val lobes = 8
        val amp = when (mood) {
            CompanionMood.LISTENING -> baseRadius * (0.09f + rmsLevel * 0.06f)
            CompanionMood.THINKING -> baseRadius * 0.11f
            else -> baseRadius * 0.075f
        }
        val rot = if (mood == CompanionMood.THINKING) fastSpin * 0.5f else slowRotate
        val steps = 96
        val path = Path()
        for (i in 0..steps) {
            val theta = (i.toFloat() / steps) * (2f * PI.toFloat())
            val r = baseRadius + sin(theta * lobes + rot) * amp
            val px = cx + cos(theta) * r
            val py = cy + sin(theta) * r
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        drawPath(path = path, color = fillColor)
        drawPath(path = path, color = glowColor.copy(alpha = 0.35f), style = Stroke(width = 1.6f))

        // Friendly expressive Justin face (eyes + subtle smile / voice bars)
        val bobY = if (mood == CompanionMood.IDLE) (breath - 0.5f) * 3f else 0f
        val eyeY = cy - baseRadius * 0.08f + bobY
        val eyeOffsetX = baseRadius * 0.28f

        when (mood) {
            CompanionMood.SPEAKING -> {
                val barH1 = baseRadius * (0.24f + cadence * 0.26f)
                val barH2 = baseRadius * (0.48f - cadence * 0.24f)
                val barW = baseRadius * 0.14f
                drawRoundRect(
                    color = faceColor,
                    topLeft = Offset(cx - eyeOffsetX - barW / 2f, cy - barH1 / 2f),
                    size = Size(barW, barH1),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                )
                drawRoundRect(
                    color = faceColor,
                    topLeft = Offset(cx - barW / 2f, cy - barH2 / 2f),
                    size = Size(barW, barH2),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                )
                drawRoundRect(
                    color = faceColor,
                    topLeft = Offset(cx + eyeOffsetX - barW / 2f, cy - barH1 / 2f),
                    size = Size(barW, barH1),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                )
            }
            CompanionMood.LISTENING -> {
                val eyeR = baseRadius * (0.12f + rmsLevel * 0.05f)
                drawCircle(faceColor, radius = eyeR, center = Offset(cx - eyeOffsetX, eyeY))
                drawCircle(faceColor, radius = eyeR, center = Offset(cx + eyeOffsetX, eyeY))
            }
            else -> {
                val eyeW = baseRadius * 0.14f
                val eyeH = baseRadius * 0.22f
                drawRoundRect(
                    color = faceColor,
                    topLeft = Offset(cx - eyeOffsetX - eyeW / 2f, eyeY - eyeH / 2f),
                    size = Size(eyeW, eyeH),
                    cornerRadius = CornerRadius(eyeW / 2f, eyeW / 2f)
                )
                drawRoundRect(
                    color = faceColor,
                    topLeft = Offset(cx + eyeOffsetX - eyeW / 2f, eyeY - eyeH / 2f),
                    size = Size(eyeW, eyeH),
                    cornerRadius = CornerRadius(eyeW / 2f, eyeW / 2f)
                )
                // Subtle warm smile arc
                val smileW = baseRadius * 0.34f
                val smileH = baseRadius * 0.16f
                drawArc(
                    color = faceColor,
                    startAngle = 15f,
                    sweepAngle = 150f,
                    useCenter = false,
                    topLeft = Offset(cx - smileW / 2f, eyeY + baseRadius * 0.12f),
                    size = Size(smileW, smileH),
                    style = Stroke(width = 2.8f)
                )
            }
        }
    }
}
