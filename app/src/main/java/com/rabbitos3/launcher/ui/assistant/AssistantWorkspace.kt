package com.rabbitos3.launcher.ui.assistant

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rabbitos3.launcher.ai.AssistantUiState
import com.rabbitos3.launcher.ai.LocalEngineStatus
import com.rabbitos3.launcher.ai.VoiceState
import com.rabbitos3.launcher.data.ChatMessage
import com.rabbitos3.launcher.data.LauncherConfig
import com.rabbitos3.launcher.ui.components.CompanionMood
import com.rabbitos3.launcher.ui.components.RabbitCompanionOrb
import com.rabbitos3.launcher.ui.theme.RabbitColors
import java.io.File

@Composable
fun AssistantWorkspace(
    uiState: AssistantUiState,
    voiceState: VoiceState,
    localStatus: LocalEngineStatus,
    config: LauncherConfig,
    isOnline: Boolean,
    isLocalOfflineMode: Boolean,
    pendingImageFile: File?,
    onSendMessage: (String) -> Unit,
    onToggleVoicePtt: () -> Unit,
    onStopAll: () -> Unit,
    onCaptureVisionPhoto: () -> Unit,
    onClearPendingPhoto: () -> Unit,
    onDismissError: () -> Unit,
    onOpenMemoryVault: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    val mood = when {
        voiceState.isListening -> CompanionMood.LISTENING
        uiState.isThinking || localStatus.isLoading -> CompanionMood.THINKING
        voiceState.isSpeaking -> CompanionMood.SPEAKING
        else -> CompanionMood.IDLE
    }

    val statusSubtitle = when {
        voiceState.isListening -> "listening... release or tap to send"
        localStatus.isLoading -> "loading offline model (${localStatus.loadedModelName ?: "litert"})..."
        uiState.isThinking -> if (uiState.streamingEngine == "local") {
            "thinking locally · offline"
        } else {
            "thinking · ${config.geminiModel}"
        }
        voiceState.isSpeaking -> "speaking · tap stop to silence"
        isLocalOfflineMode -> {
            val localName = File(config.localModelPath).name.takeIf { config.localModelPath.isNotBlank() }
                ?: "no model downloaded"
            "offline local · $localName"
        }
        config.geminiApiKey.isNotBlank() -> "ready · ${config.geminiModel} · ${uiState.memories.size} memories"
        else -> "setup required · add gemini key or offline model"
    }

    LaunchedEffect(uiState.messages.size, uiState.streamingReply.length) {
        val total = uiState.messages.size + if (uiState.isThinking) 1 else 0
        if (total > 0) {
            listState.animateScrollToItem(total - 1)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(RabbitColors.Black)
    ) {
        // Top Rabbit r1 Companion Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RabbitCompanionOrb(
                mood = mood,
                isLocalOffline = isLocalOfflineMode,
                rmsLevel = voiceState.rmsLevel,
                size = if (uiState.messages.isEmpty()) 78.dp else 54.dp,
                modifier = Modifier.clickable {
                    if (uiState.isThinking || voiceState.isSpeaking) {
                        onStopAll()
                    } else {
                        onToggleVoicePtt()
                    }
                }
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isLocalOfflineMode) "r1 // local ai" else "r1 // gemini",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = RabbitColors.TextPrimary
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = statusSubtitle,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = if (isLocalOfflineMode) RabbitColors.Online else RabbitColors.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (voiceState.isSpeaking || uiState.isThinking) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = RabbitColors.DangerMuted,
                    border = BorderStroke(1.dp, RabbitColors.Danger),
                    onClick = onStopAll
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = "Stop",
                        tint = RabbitColors.Danger,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(16.dp)
                    )
                }
            }
        }

        // Error banner (dismissible)
        val banner = uiState.errorBanner ?: voiceState.voiceError
        if (!banner.isNullOrBlank()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                shape = RoundedCornerShape(10.dp),
                color = RabbitColors.DangerMuted,
                border = BorderStroke(1.dp, RabbitColors.Danger)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = banner,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = RabbitColors.TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss",
                        tint = RabbitColors.Danger,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable(onClick = onDismissError)
                    )
                }
            }
        }

        // Continuous Conversation Stream or Onboarding Empty State
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (uiState.messages.isEmpty() && !uiState.isThinking) {
                EmptyRabbitOnboarding(
                    hasGeminiKey = config.geminiApiKey.isNotBlank(),
                    hasLocalModel = config.localModelPath.isNotBlank() && File(config.localModelPath).exists(),
                    hasGeminiContext = uiState.geminiContext.isNotBlank(),
                    memoryCount = uiState.memories.size,
                    isOnline = isOnline,
                    onOpenSettings = onOpenSettings,
                    onOpenMemoryVault = onOpenMemoryVault,
                    onQuickPrompt = { prompt -> onSendMessage(prompt) }
                )
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(uiState.messages, key = { it.id }) { msg ->
                        ConversationCard(message = msg)
                    }
                    if (uiState.isThinking) {
                        item(key = "streaming") {
                            StreamingCard(
                                text = uiState.streamingReply,
                                engine = uiState.streamingEngine
                            )
                        }
                    }
                }
            }
        }

        // Live partial speech preview while holding/tapping PTT
        if (voiceState.isListening && voiceState.partialTranscript.isNotBlank()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                shape = RoundedCornerShape(10.dp),
                color = RabbitColors.OrangeMuted,
                border = BorderStroke(1.dp, RabbitColors.Orange)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = RabbitColors.Orange,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = voiceState.partialTranscript,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = RabbitColors.TextPrimary
                    )
                }
            }
        }

        // Attached Vision photo pill
        if (pendingImageFile != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = RabbitColors.SurfaceElevated,
                    border = BorderStroke(1.dp, RabbitColors.Orange)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoCamera,
                            contentDescription = null,
                            tint = RabbitColors.Orange,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "vision photo attached",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = RabbitColors.TextPrimary
                        )
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Remove photo",
                            tint = RabbitColors.TextSecondary,
                            modifier = Modifier
                                .size(14.dp)
                                .clickable(onClick = onClearPendingPhoto)
                        )
                    }
                }
            }
        }

        // Bottom Rabbit r1 Tactile Input & PTT Dock
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(RabbitColors.Black)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Vision Camera button
            Surface(
                modifier = Modifier.size(48.dp),
                shape = RoundedCornerShape(12.dp),
                color = RabbitColors.Surface,
                border = BorderStroke(1.dp, RabbitColors.Border),
                onClick = onCaptureVisionPhoto
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.CameraAlt,
                        contentDescription = "Rabbit Vision Camera",
                        tint = if (pendingImageFile != null) RabbitColors.Orange else RabbitColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Monospace OLED Text Field
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp),
                color = RabbitColors.Surface,
                border = BorderStroke(1.dp, RabbitColors.Border)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (inputText.isEmpty()) {
                        Text(
                            text = if (config.volumeDownPtt) "ask or press vol- to speak..." else "ask anything...",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = RabbitColors.TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = RabbitColors.TextPrimary,
                            fontSize = 14.sp,
                            fontFamily = FontFamily.SansSerif
                        ),
                        cursorBrush = SolidColor(RabbitColors.Orange),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (inputText.isNotBlank() || pendingImageFile != null) {
                                    onSendMessage(inputText)
                                    inputText = ""
                                }
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Primary Luminous Orange PTT / Send / Stop Button
            val hasTextOrPhoto = inputText.isNotBlank() || pendingImageFile != null
            val buttonBg = when {
                uiState.isThinking || voiceState.isSpeaking -> RabbitColors.Danger
                voiceState.isListening -> RabbitColors.Online
                isLocalOfflineMode && !hasTextOrPhoto -> RabbitColors.Online
                else -> RabbitColors.Orange
            }
            Surface(
                modifier = Modifier.size(48.dp),
                shape = RoundedCornerShape(12.dp),
                color = buttonBg,
                onClick = {
                    when {
                        uiState.isThinking || voiceState.isSpeaking -> onStopAll()
                        hasTextOrPhoto -> {
                            onSendMessage(inputText)
                            inputText = ""
                        }
                        else -> onToggleVoicePtt()
                    }
                }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = when {
                            uiState.isThinking || voiceState.isSpeaking -> Icons.Rounded.Stop
                            hasTextOrPhoto -> Icons.AutoMirrored.Rounded.Send
                            voiceState.isListening -> Icons.Rounded.GraphicEq
                            else -> Icons.Rounded.Mic
                        },
                        contentDescription = "PTT / Send",
                        tint = RabbitColors.Black,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ConversationCard(message: ChatMessage) {
    val isUser = message.role == "user"
    val accent = when (message.engine) {
        "local" -> RabbitColors.Online
        "system" -> RabbitColors.TextSecondary
        else -> RabbitColors.Orange
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(if (isUser) 0.84f else 0.96f),
            shape = RoundedCornerShape(14.dp),
            color = if (isUser) RabbitColors.SurfaceElevated else RabbitColors.Surface,
            border = BorderStroke(
                1.dp,
                if (isUser) RabbitColors.BorderStrong else RabbitColors.Border
            )
        ) {
            Column(modifier = Modifier.padding(13.dp)) {
                if (!isUser) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = 6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(accent)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = when (message.engine) {
                                "local" -> "local offline"
                                "system" -> "system"
                                else -> "gemini"
                            },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = accent
                        )
                    }
                } else if (message.imagePath != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoCamera,
                            contentDescription = null,
                            tint = RabbitColors.Orange,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "vision capture",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = RabbitColors.Orange
                        )
                    }
                }

                Text(
                    text = message.content,
                    color = RabbitColors.TextPrimary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )

                if (message.savedMemories.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    message.savedMemories.forEach { fact ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(RabbitColors.OrangeMuted)
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BookmarkAdded,
                                contentDescription = null,
                                tint = RabbitColors.Orange,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "saved: $fact",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = RabbitColors.Orange,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StreamingCard(text: String, engine: String) {
    val accent = if (engine == "local") RabbitColors.Online else RabbitColors.Orange
    Surface(
        modifier = Modifier.fillMaxWidth(0.96f),
        shape = RoundedCornerShape(14.dp),
        color = RabbitColors.Surface,
        border = BorderStroke(1.dp, accent)
    ) {
        Column(modifier = Modifier.padding(13.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (engine == "local") "local offline · streaming" else "gemini · streaming",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
            }
            Text(
                text = if (text.isBlank()) "▌" else "$text ▌",
                color = RabbitColors.TextPrimary,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        }
    }
}

@Composable
private fun EmptyRabbitOnboarding(
    hasGeminiKey: Boolean,
    hasLocalModel: Boolean,
    hasGeminiContext: Boolean,
    memoryCount: Int,
    isOnline: Boolean,
    onOpenSettings: () -> Unit,
    onOpenMemoryVault: () -> Unit,
    onQuickPrompt: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "one continuous assistant.",
            fontFamily = FontFamily.Monospace,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = RabbitColors.TextPrimary
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Gemini online + LiteRT-LM offline, sharing one local memory vault on your Pixel 4a.",
            fontSize = 13.sp,
            color = RabbitColors.TextSecondary,
            lineHeight = 19.sp
        )
        Spacer(Modifier.height(18.dp))

        if (!hasGeminiKey || !hasLocalModel) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = RabbitColors.Surface,
                border = BorderStroke(1.dp, RabbitColors.Border)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "quick setup",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = RabbitColors.Orange
                    )
                    if (!hasGeminiKey) {
                        OnboardingRow(
                            icon = Icons.Rounded.Settings,
                            title = "Connect Gemini API key",
                            subtitle = "Enable Gemini 4 + Google Search + Vision",
                            onClick = onOpenSettings
                        )
                    }
                    if (!hasLocalModel) {
                        OnboardingRow(
                            icon = Icons.Rounded.Settings,
                            title = "Download Offline AI (~600 MB)",
                            subtitle = if (isOnline) "Qwen3 0.6B runs 100% offline on Pixel 4a" else "Connect Wi-Fi to download local model",
                            onClick = onOpenSettings
                        )
                    }
                    if (!hasGeminiContext) {
                        OnboardingRow(
                            icon = Icons.Rounded.Psychology,
                            title = "Import your Gemini Context",
                            subtitle = "Paste your Saved Info & personal instructions",
                            onClick = onOpenMemoryVault
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }

        // Quick voice/text starter chips
        val starters = listOf(
            "Recuerda que mi dispositivo principal es un Pixel 4a",
            "¿Qué sabes sobre mí en tu memoria local?",
            "Dame un resumen rápido de mi contexto actual"
        )
        Text(
            text = if (memoryCount > 0) "try asking ($memoryCount local memories)" else "try asking",
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            color = RabbitColors.TextMuted,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        starters.forEach { prompt ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp),
                shape = RoundedCornerShape(10.dp),
                color = RabbitColors.Surface,
                border = BorderStroke(1.dp, RabbitColors.Border),
                onClick = { onQuickPrompt(prompt) }
            ) {
                Text(
                    text = prompt,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = RabbitColors.TextSecondary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun OnboardingRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(RabbitColors.SurfaceElevated)
            .clickable(onClick = onClick)
            .padding(11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = RabbitColors.Orange,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = RabbitColors.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                color = RabbitColors.TextSecondary,
                fontSize = 11.sp
            )
        }
    }
}
