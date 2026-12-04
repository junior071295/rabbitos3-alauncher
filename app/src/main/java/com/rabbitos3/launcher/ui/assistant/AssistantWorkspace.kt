package com.rabbitos3.launcher.ui.assistant

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rabbitos3.launcher.ai.AssistantUiState
import com.rabbitos3.launcher.ai.LearningActivityState
import com.rabbitos3.launcher.ai.LocalEngineStatus
import com.rabbitos3.launcher.ai.VoiceState
import com.rabbitos3.launcher.data.ChatMessage
import com.rabbitos3.launcher.data.LauncherConfig
import com.rabbitos3.launcher.ui.components.CompanionMood
import com.rabbitos3.launcher.ui.components.JustinCompanionOrb
import com.rabbitos3.launcher.ui.components.safeImeAndBottomCutoutPadding
import java.io.File

@Composable
fun AssistantWorkspace(
    uiState: AssistantUiState,
    learningState: LearningActivityState,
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
    val cs = MaterialTheme.colorScheme
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val isKeyboardOpen = imeBottomPx > 0

    val mood = when {
        voiceState.isListening -> CompanionMood.LISTENING
        uiState.isThinking || localStatus.isLoading -> CompanionMood.THINKING
        voiceState.isSpeaking || voiceState.isSynthesizingNeural -> CompanionMood.SPEAKING
        else -> CompanionMood.IDLE
    }

    val openTasksCount = remember(uiState.thoughts) { uiState.thoughts.count { !it.done } }

    val statusSubtitle = when {
        voiceState.isListening -> "Escuchando... toca o suelta para enviar"
        localStatus.isLoading -> "Cargando modelo local (${localStatus.loadedModelName ?: "LiteRT"})..."
        uiState.isThinking -> when {
            uiState.activeSearchQueries.isNotEmpty() ->
                "Buscando en internet: ${uiState.activeSearchQueries.last().take(36)}..."
            uiState.streamingEngine == "local" -> {
                val hint = uiState.activeRoutingHint.takeIf { it.isNotBlank() } ?: localStatus.activeBackend
                "Pensando en local ($hint)..."
            }
            else ->
                "Pensando con ${config.geminiModel}..."
        }
        voiceState.isSynthesizingNeural -> "Generando voz natural (${voiceState.activeVoiceEngine})..."
        voiceState.isSpeaking -> if (voiceState.activeVoiceEngine.isNotBlank()) {
            "Hablando · ${voiceState.activeVoiceEngine}"
        } else {
            "Hablando · toca detener para silenciar"
        }
        learningState.isActive && !learningState.statusText.isNullOrBlank() -> learningState.statusText
        isLocalOfflineMode -> {
            val localName = File(config.localModelPath).name.takeIf { config.localModelPath.isNotBlank() }
                ?: "sin modelo local"
            val accelSuffix = if (localStatus.isLoaded) " · ${localStatus.activeBackend}" else ""
            "Offline · $localName$accelSuffix · ${uiState.knowledge.size} fichas"
        }
        !learningState.lastSummary.isNullOrBlank() ->
            "Aprendió ${learningState.lastSummary} · $openTasksCount ideas/metas"
        config.geminiApiKey.isNotBlank() ->
            "${config.geminiModel} · ${uiState.memories.size} mem · ${uiState.knowledge.size} offline"
        else -> "Configura tu Gemini API key o descarga un modelo offline"
    }

    // Automatically push chat list upward in lockstep whenever the keyboard opens/resizes or new content streams!
    LaunchedEffect(imeBottomPx, uiState.messages.size, uiState.streamingReply.length, uiState.isThinking) {
        val total = uiState.messages.size + if (uiState.isThinking) 1 else 0
        if (total > 0) {
            if (isKeyboardOpen) {
                listState.scrollToItem(total - 1, scrollOffset = 10_000)
            } else {
                listState.animateScrollToItem(total - 1)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(cs.background)
    ) {
        // Expressive Justin Companion Header (compacts slightly when keyboard opens for extra chat visibility)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = if (isKeyboardOpen) 3.dp else 6.dp),
            shape = RoundedCornerShape(if (isKeyboardOpen) 22.dp else 28.dp),
            color = cs.surfaceContainerLow,
            tonalElevation = 1.dp
        ) {
            Row(
                modifier = Modifier.padding(
                    horizontal = 14.dp,
                    vertical = if (isKeyboardOpen) 6.dp else 10.dp
                ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                JustinCompanionOrb(
                    mood = mood,
                    isLocalOffline = isLocalOfflineMode,
                    rmsLevel = voiceState.rmsLevel,
                    size = when {
                        isKeyboardOpen -> 38.dp
                        uiState.messages.isEmpty() -> 70.dp
                        else -> 52.dp
                    },
                    modifier = Modifier.clickable {
                        if (uiState.isThinking || voiceState.isSpeaking) {
                            onStopAll()
                        } else {
                            onToggleVoicePtt()
                        }
                    }
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (isLocalOfflineMode) "Justin · Offline" else "Justin",
                            style = if (isKeyboardOpen) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                            color = cs.onSurface
                        )
                        if (learningState.isActive) {
                            Spacer(Modifier.width(8.dp))
                            CircularProgressIndicator(
                                modifier = Modifier.size(13.dp),
                                strokeWidth = 2.dp,
                                color = cs.tertiary
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = statusSubtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        fontSize = 12.sp,
                        color = when {
                            learningState.isActive -> cs.tertiary
                            isLocalOfflineMode -> cs.tertiary
                            else -> cs.onSurfaceVariant
                        },
                        maxLines = if (isKeyboardOpen) 1 else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (voiceState.isSpeaking || uiState.isThinking) {
                    Surface(
                        shape = CircleShape,
                        color = cs.errorContainer,
                        onClick = onStopAll
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = "Detener",
                            tint = cs.onErrorContainer,
                            modifier = Modifier
                                .padding(9.dp)
                                .size(18.dp)
                        )
                    }
                }
            }
        }

        // Dismissible Error Banner
        val banner = uiState.errorBanner ?: voiceState.voiceError
        if (!banner.isNullOrBlank()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(18.dp),
                color = cs.errorContainer
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = banner,
                        style = MaterialTheme.typography.bodyMedium,
                        fontSize = 12.sp,
                        color = cs.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Cerrar",
                        tint = cs.onErrorContainer,
                        modifier = Modifier
                            .size(18.dp)
                            .clickable(onClick = onDismissError)
                    )
                }
            }
        }

        // Conversation Stream or Expressive Onboarding
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (uiState.messages.isEmpty() && !uiState.isThinking) {
                JustinEmptyOnboarding(
                    hasGeminiKey = config.geminiApiKey.isNotBlank(),
                    hasLocalModel = config.localModelPath.isNotBlank() && File(config.localModelPath).exists(),
                    hasGeminiContext = uiState.geminiContext.isNotBlank(),
                    dailyAdvice = uiState.dailyAdvice,
                    memoryCount = uiState.memories.size,
                    knowledgeCount = uiState.knowledge.size,
                    thoughtsCount = openTasksCount,
                    isOnline = isOnline,
                    onOpenSettings = onOpenSettings,
                    onOpenMemoryVault = onOpenMemoryVault,
                    onQuickPrompt = { prompt -> onSendMessage(prompt) }
                )
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(uiState.messages, key = { it.id }) { msg ->
                        ExpressiveMessageBubble(message = msg)
                    }
                    if (uiState.isThinking) {
                        item(key = "streaming") {
                            ExpressiveStreamingBubble(
                                text = uiState.streamingReply,
                                engine = uiState.streamingEngine,
                                searchQueries = uiState.activeSearchQueries
                            )
                        }
                    }
                }
            }
        }

        // Live Partial Speech Preview
        AnimatedVisibility(visible = voiceState.isListening && voiceState.partialTranscript.isNotBlank()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(20.dp),
                color = cs.primaryContainer
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = cs.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = voiceState.partialTranscript,
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onPrimaryContainer
                    )
                }
            }
        }

        // Pending Vision Photo Chip
        if (pendingImageFile != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = cs.secondaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoCamera,
                            contentDescription = null,
                            tint = cs.onSecondaryContainer,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Foto adjunta para Vision",
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.onSecondaryContainer
                        )
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Quitar foto",
                            tint = cs.onSecondaryContainer,
                            modifier = Modifier
                                .size(15.dp)
                                .clickable(onClick = onClearPendingPhoto)
                        )
                    }
                }
            }
        }

        // Floating Material 3 Expressive Input & PTT Pill Dock (smoothly rises ABOVE keyboard!)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(cs.background)
                .safeImeAndBottomCutoutPadding()
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(30.dp),
                color = cs.surfaceContainerHigh,
                tonalElevation = 2.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        modifier = Modifier.size(44.dp),
                        shape = CircleShape,
                        color = if (pendingImageFile != null) cs.secondaryContainer else cs.surfaceContainerHighest,
                        onClick = onCaptureVisionPhoto
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.CameraAlt,
                                contentDescription = "Cámara Vision",
                                tint = if (pendingImageFile != null) cs.onSecondaryContainer else cs.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (inputText.isEmpty()) {
                            Text(
                                text = if (config.volumeDownPtt) "Habla con Justin o Vol−..." else "Escribe a Justin...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = cs.onSurface),
                            cursorBrush = SolidColor(cs.primary),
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

                    val hasTextOrPhoto = inputText.isNotBlank() || pendingImageFile != null
                    val targetActionBg = when {
                        uiState.isThinking || voiceState.isSpeaking -> cs.error
                        voiceState.isListening -> cs.tertiary
                        isLocalOfflineMode && !hasTextOrPhoto -> cs.tertiary
                        else -> cs.primary
                    }
                    val actionBg by animateColorAsState(
                        targetValue = targetActionBg,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "actionBg"
                    )
                    val actionFg = when {
                        uiState.isThinking || voiceState.isSpeaking -> cs.onError
                        voiceState.isListening -> cs.onTertiary
                        isLocalOfflineMode && !hasTextOrPhoto -> cs.onTertiary
                        else -> cs.onPrimary
                    }

                    Surface(
                        modifier = Modifier.size(46.dp),
                        shape = CircleShape,
                        color = actionBg,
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
                                contentDescription = "Hablar o Enviar",
                                tint = actionFg,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpressiveMessageBubble(message: ChatMessage) {
    val cs = MaterialTheme.colorScheme
    val isUser = message.role == "user"
    val bubbleShape = if (isUser) {
        RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 24.dp, bottomEnd = 6.dp)
    } else {
        RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 6.dp, bottomEnd = 24.dp)
    }

    val bubbleBg = when {
        isUser -> cs.primaryContainer
        message.engine == "system" -> cs.surfaceContainer
        else -> cs.surfaceContainerLow
    }
    val textColor = if (isUser) cs.onPrimaryContainer else cs.onSurface

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(if (isUser) 0.84f else 0.94f),
            shape = bubbleShape,
            color = bubbleBg,
            tonalElevation = if (isUser) 0.dp else 1.dp
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp)) {
                if (!isUser) {
                    val badgeBg = when (message.engine) {
                        "local" -> cs.tertiaryContainer
                        "system" -> cs.surfaceContainerHighest
                        else -> cs.secondaryContainer
                    }
                    val badgeFg = when (message.engine) {
                        "local" -> cs.onTertiaryContainer
                        "system" -> cs.onSurfaceVariant
                        else -> cs.onSecondaryContainer
                    }
                    Surface(
                        shape = CircleShape,
                        color = badgeBg,
                        modifier = Modifier.padding(bottom = 8.dp)
                    ) {
                        Text(
                            text = when (message.engine) {
                                "local" -> "Justin · Offline"
                                "system" -> "Justin · Sistema"
                                else -> "Justin · Gemini"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = badgeFg,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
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
                            tint = cs.onPrimaryContainer,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Foto Vision",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onPrimaryContainer
                        )
                    }
                }

                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyLarge,
                    color = textColor
                )

                if (message.savedMemories.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    message.savedMemories.forEach { fact ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = cs.primaryContainer.copy(alpha = 0.7f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.BookmarkAdded,
                                    contentDescription = null,
                                    tint = cs.onPrimaryContainer,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Guardado: $fact",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onPrimaryContainer,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                if (message.learnedKnowledge.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    message.learnedKnowledge.forEach { item ->
                        val isWebSearch = item.startsWith("Google Search", ignoreCase = true)
                        val containerColor = if (isWebSearch) {
                            cs.primaryContainer.copy(alpha = 0.8f)
                        } else {
                            cs.tertiaryContainer.copy(alpha = 0.75f)
                        }
                        val contentColor = if (isWebSearch) cs.onPrimaryContainer else cs.onTertiaryContainer
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = containerColor,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (isWebSearch) Icons.Rounded.Search else Icons.Rounded.AutoStories,
                                    contentDescription = null,
                                    tint = contentColor,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (isWebSearch) item else "Offline: $item",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = contentColor,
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
}

@Composable
private fun ExpressiveStreamingBubble(
    text: String,
    engine: String,
    searchQueries: List<String> = emptyList()
) {
    val cs = MaterialTheme.colorScheme
    val isLocal = engine == "local"
    Surface(
        modifier = Modifier.fillMaxWidth(0.94f),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 6.dp, bottomEnd = 24.dp),
        color = if (isLocal) cs.tertiaryContainer.copy(alpha = 0.35f) else cs.surfaceContainerHigh
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp)) {
            Text(
                text = when {
                    isLocal -> "Justin · Offline · escribiendo..."
                    searchQueries.isNotEmpty() -> "Justin · Gemini · buscando en internet..."
                    else -> "Justin · Gemini · escribiendo..."
                },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (isLocal) cs.tertiary else cs.primary,
                modifier = Modifier.padding(bottom = 6.dp)
            )
            if (searchQueries.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = cs.primaryContainer.copy(alpha = 0.8f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = cs.onPrimaryContainer,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Google: ${searchQueries.last()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Text(
                text = if (text.isBlank()) "▌" else "$text ▌",
                style = MaterialTheme.typography.bodyLarge,
                color = cs.onSurface
            )
        }
    }
}

@Composable
private fun JustinEmptyOnboarding(
    hasGeminiKey: Boolean,
    hasLocalModel: Boolean,
    hasGeminiContext: Boolean,
    dailyAdvice: String,
    memoryCount: Int,
    knowledgeCount: Int,
    thoughtsCount: Int,
    isOnline: Boolean,
    onOpenSettings: () -> Unit,
    onOpenMemoryVault: () -> Unit,
    onQuickPrompt: (String) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Hola, soy Justin.",
            style = MaterialTheme.typography.displaySmall,
            color = cs.onBackground
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Aprendo de ti en cada plática, organizo tus ideas e investigo en la web para ayudarte incluso sin internet.",
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onSurfaceVariant
        )
        Spacer(Modifier.height(14.dp))

        if (dailyAdvice.isNotBlank()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                shape = RoundedCornerShape(22.dp),
                color = cs.primaryContainer.copy(alpha = 0.7f),
                onClick = onOpenMemoryVault
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lightbulb,
                        contentDescription = null,
                        tint = cs.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Consejo de Justin",
                            style = MaterialTheme.typography.labelLarge,
                            color = cs.onPrimaryContainer
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = dailyAdvice,
                            style = MaterialTheme.typography.bodyMedium,
                            fontSize = 12.sp,
                            color = cs.onPrimaryContainer
                        )
                    }
                }
            }
        }

        if (!hasGeminiKey || !hasLocalModel || !hasGeminiContext) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = cs.surfaceContainerLow
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Configuración rápida",
                        style = MaterialTheme.typography.labelLarge,
                        color = cs.primary,
                        modifier = Modifier.padding(start = 4.dp, bottom = 2.dp)
                    )
                    if (!hasGeminiKey) {
                        OnboardingTile(
                            icon = Icons.Rounded.Settings,
                            title = "Conectar Gemini API key",
                            subtitle = "Activa investigación web, reflexión automática y Vision",
                            onClick = onOpenSettings
                        )
                    }
                    if (!hasLocalModel) {
                        OnboardingTile(
                            icon = Icons.Rounded.Settings,
                            title = "Descargar IA Offline (~600 MB)",
                            subtitle = if (isOnline) "Qwen3 0.6B corre 100% sin internet en Pixel 4a" else "Conéctate a Wi-Fi para descargar",
                            onClick = onOpenSettings
                        )
                    }
                    if (!hasGeminiContext) {
                        OnboardingTile(
                            icon = Icons.Rounded.Psychology,
                            title = "Importar tu contexto de Gemini",
                            subtitle = "Pega tu Saved Info y deja que Justin te conozca",
                            onClick = onOpenMemoryVault
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }

        val starters = listOf(
            "Ayúdame a organizar mis metas y pendientes de esta semana",
            "Dame un consejo práctico según lo que ya sabes de mí",
            "Investiga lo más importante hoy sobre IA y guárdalo offline"
        )
        Text(
            text = if (memoryCount + knowledgeCount + thoughtsCount > 0) {
                "$thoughtsCount ideas · $memoryCount memorias · $knowledgeCount notas offline"
            } else {
                "Prueba hablar con Justin"
            },
            style = MaterialTheme.typography.labelMedium,
            color = cs.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
        )
        starters.forEach { prompt ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp),
                shape = RoundedCornerShape(18.dp),
                color = cs.surfaceContainerLow,
                onClick = { onQuickPrompt(prompt) }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = cs.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = prompt,
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun OnboardingTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(cs.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(cs.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = cs.onPrimaryContainer,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontSize = 14.sp,
                color = cs.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                fontSize = 11.sp,
                color = cs.onSurfaceVariant
            )
        }
    }
}
