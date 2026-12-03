package com.rabbitos3.launcher.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rabbitos3.launcher.ui.theme.RabbitColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class CompanionMood {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING
}

@Composable
fun RabbitCompanionOrb(
    mood: CompanionMood,
    isLocalOffline: Boolean,
    rmsLevel: Float = 0f,
    size: Dp = 76.dp,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "rabbitOrb")
    val breath by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2_200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breath"
    )
    val spin by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "spin"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.2f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 480),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val accent = if (isLocalOffline) RabbitColors.Online else RabbitColors.Orange

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        val radius = minOf(w, h) * 0.42f

        // Outer reactive halo
        when (mood) {
            CompanionMood.LISTENING -> {
                val boost = radius * (0.12f + rmsLevel * 0.25f)
                drawCircle(
                    color = accent.copy(alpha = 0.22f),
                    radius = radius + boost,
                    center = Offset(cx, cy)
                )
                drawCircle(
                    color = accent.copy(alpha = 0.7f),
                    radius = radius + boost * 0.45f,
                    center = Offset(cx, cy),
                    style = Stroke(width = 2.5f)
                )
            }
            CompanionMood.THINKING -> {
                drawCircle(
                    color = accent.copy(alpha = 0.14f),
                    radius = radius * 1.12f,
                    center = Offset(cx, cy)
                )
                for (i in 0 until 3) {
                    val angle = spin + (i * (2 * PI / 3)).toFloat()
                    val ox = cx + cos(angle) * (radius * 1.08f)
                    val oy = cy + sin(angle) * (radius * 1.08f)
                    drawCircle(
                        color = accent.copy(alpha = 0.9f),
                        radius = 3.5f,
                        center = Offset(ox, oy)
                    )
                }
            }
            CompanionMood.SPEAKING -> {
                drawCircle(
                    color = accent.copy(alpha = 0.16f + pulse * 0.12f),
                    radius = radius * (1.05f + pulse * 0.1f),
                    center = Offset(cx, cy)
                )
            }
            CompanionMood.IDLE -> {
                drawCircle(
                    color = accent.copy(alpha = 0.08f + breath * 0.06f),
                    radius = radius * (1.02f + breath * 0.04f),
                    center = Offset(cx, cy)
                )
            }
        }

        // Core dark hardware bezel
        drawCircle(
            color = Color(0xFF111111),
            radius = radius,
            center = Offset(cx, cy)
        )
        drawCircle(
            color = if (mood == CompanionMood.IDLE) RabbitColors.BorderStrong else accent,
            radius = radius,
            center = Offset(cx, cy),
            style = Stroke(width = 2f)
        )

        // Minimalist geometric Rabbit silhouette inside bezel
        val bobY = if (mood == CompanionMood.IDLE) (breath - 0.5f) * 3.5f else 0f
        val headY = cy + radius * 0.12f + bobY
        val headW = radius * 1.02f
        val headH = radius * 0.72f

        // Left & right ears
        val earPath = Path().apply {
            val earW = radius * 0.22f
            val earH = radius * 0.56f
            // Left ear
            moveTo(cx - radius * 0.30f, headY - headH * 0.35f)
            lineTo(cx - radius * 0.36f, headY - headH * 0.35f - earH)
            lineTo(cx - radius * 0.36f + earW, headY - headH * 0.35f - earH)
            lineTo(cx - radius * 0.10f, headY - headH * 0.35f)
            close()
            // Right ear
            moveTo(cx + radius * 0.10f, headY - headH * 0.35f)
            lineTo(cx + radius * 0.36f - earW, headY - headH * 0.35f - earH)
            lineTo(cx + radius * 0.36f, headY - headH * 0.35f - earH)
            lineTo(cx + radius * 0.30f, headY - headH * 0.35f)
            close()
        }
        drawPath(earPath, color = accent)

        // Rounded head body
        drawRoundRect(
            color = accent,
            topLeft = Offset(cx - headW / 2f, headY - headH / 2f),
            size = Size(headW, headH),
            cornerRadius = CornerRadius(headH * 0.45f, headH * 0.45f)
        )

        // Expressive LED eyes / voice bars
        val eyeY = headY + headH * 0.02f
        val eyeOffsetX = headW * 0.21f
        when (mood) {
            CompanionMood.SPEAKING -> {
                val barH = headH * (0.18f + pulse * 0.22f)
                drawRoundRect(
                    color = RabbitColors.Black,
                    topLeft = Offset(cx - eyeOffsetX - 3f, eyeY - barH / 2f),
                    size = Size(6f, barH),
                    cornerRadius = CornerRadius(3f, 3f)
                )
                drawRoundRect(
                    color = RabbitColors.Black,
                    topLeft = Offset(cx + eyeOffsetX - 3f, eyeY - barH / 2f),
                    size = Size(6f, barH),
                    cornerRadius = CornerRadius(3f, 3f)
                )
            }
            CompanionMood.LISTENING -> {
                val eyeR = (radius * 0.10f) * (1f + rmsLevel * 0.35f)
                drawCircle(RabbitColors.Black, radius = eyeR, center = Offset(cx - eyeOffsetX, eyeY))
                drawCircle(RabbitColors.Black, radius = eyeR, center = Offset(cx + eyeOffsetX, eyeY))
            }
            else -> {
                val eyeR = radius * 0.09f
                drawCircle(RabbitColors.Black, radius = eyeR, center = Offset(cx - eyeOffsetX, eyeY))
                drawCircle(RabbitColors.Black, radius = eyeR, center = Offset(cx + eyeOffsetX, eyeY))
            }
        }
    }
}
