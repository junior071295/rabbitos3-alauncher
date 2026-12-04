package com.rabbitos3.launcher

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.rabbitos3.launcher.ai.AssistantCoordinator
import com.rabbitos3.launcher.ai.GeminiInteractionsClient
import com.rabbitos3.launcher.ai.LocalLiteRtEngine
import com.rabbitos3.launcher.ai.ModelDownloadManager
import com.rabbitos3.launcher.ai.OfflineModelPreset
import com.rabbitos3.launcher.ai.VoiceController
import com.rabbitos3.launcher.data.AiRoutingMode
import com.rabbitos3.launcher.data.DeviceSnapshot
import com.rabbitos3.launcher.data.LauncherConfig
import com.rabbitos3.launcher.data.LauncherPrefs
import com.rabbitos3.launcher.data.LocalMemoryDb
import com.rabbitos3.launcher.data.SystemController
import com.rabbitos3.launcher.sensor.ShakeDetector
import com.rabbitos3.launcher.ui.assistant.AssistantWorkspace
import com.rabbitos3.launcher.ui.components.JustinStatusBar
import com.rabbitos3.launcher.ui.components.safeTopAndCutoutPadding
import com.rabbitos3.launcher.ui.memory.MemoryVaultOverlay
import com.rabbitos3.launcher.ui.settings.JustinSettingsOverlay
import com.rabbitos3.launcher.ui.theme.JustinTheme
import com.rabbitos3.launcher.ui.theme.isEffectiveDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class MainActivity : ComponentActivity() {

    private lateinit var launcherPrefs: LauncherPrefs
    private lateinit var systemController: SystemController
    private lateinit var memoryDb: LocalMemoryDb
    private lateinit var localEngine: LocalLiteRtEngine
    private lateinit var modelDownloadManager: ModelDownloadManager
    private lateinit var voiceController: VoiceController
    private lateinit var coordinator: AssistantCoordinator
    private lateinit var shakeDetector: ShakeDetector

    private val snapshotState = MutableStateFlow(DeviceSnapshot())
    private val settingsOpenState = MutableStateFlow(false)
    private val memoryVaultOpenState = MutableStateFlow(false)
    private val installedModelsState = MutableStateFlow<List<File>>(emptyList())
    private val pendingVisionFileState = MutableStateFlow<File?>(null)

    private var activeCameraFile: File? = null
    private var connectivityManager: ConnectivityManager? = null

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            runOnUiThread {
                refreshSnapshot()
                coordinator.runSilentIdleResearchIfDue(hasInternet = true)
            }
        }

        override fun onLost(network: Network) {
            runOnUiThread { refreshSnapshot() }
        }
    }

    private val runtimePermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            refreshSnapshot()
        }

    private val captureVisionLauncher =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
            val raw = activeCameraFile
            activeCameraFile = null
            if (success && raw != null && raw.exists()) {
                lifecycleScope.launch(Dispatchers.IO) {
                    val resized = compressVisionImage(raw)
                    pendingVisionFileState.value = resized
                }
            }
        }

    private val importModelLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                val fileName = resolveDisplayName(uri)
                lifecycleScope.launch {
                    val res = modelDownloadManager.importLocalUri(uri, fileName)
                    res.onSuccess { file ->
                        launcherPrefs.update { it.copy(localModelPath = file.absolutePath) }
                        refreshInstalledModels()
                        Toast.makeText(this@MainActivity, "Importado ${file.name}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val geminiClient = GeminiInteractionsClient()
        launcherPrefs = LauncherPrefs(this)
        systemController = SystemController(this)
        memoryDb = LocalMemoryDb(this)
        localEngine = LocalLiteRtEngine(this)
        modelDownloadManager = ModelDownloadManager(this)
        voiceController = VoiceController(this, geminiClient) { spokenText ->
            handleSendMessage(spokenText)
        }
        coordinator = AssistantCoordinator(
            appContext = applicationContext,
            memoryDb = memoryDb,
            prefs = launcherPrefs,
            geminiClient = geminiClient,
            localEngine = localEngine,
            modelDownloadManager = modelDownloadManager,
            voiceController = voiceController
        )
        shakeDetector = ShakeDetector(this) {
            if (launcherPrefs.config.value.shakeForSettings) {
                systemController.vibrateTick(launcherPrefs.config.value.hapticsEnabled)
                if (memoryVaultOpenState.value) {
                    memoryVaultOpenState.value = false
                } else {
                    settingsOpenState.value = !settingsOpenState.value
                    if (settingsOpenState.value) {
                        refreshSnapshot()
                        voiceController.refreshLocalVoices()
                    }
                }
            }
        }

        connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        runCatching { connectivityManager?.registerDefaultNetworkCallback(networkCallback) }

        refreshSnapshot()
        refreshInstalledModels()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    settingsOpenState.value -> settingsOpenState.value = false
                    memoryVaultOpenState.value -> memoryVaultOpenState.value = false
                    voiceController.state.value.isListening -> voiceController.stopListening()
                    coordinator.state.value.isThinking -> coordinator.cancelGeneration()
                }
            }
        })

        setContent {
            val config by launcherPrefs.config.collectAsState()
            val snapshot by snapshotState.collectAsState()
            val settingsOpen by settingsOpenState.collectAsState()
            val memoryOpen by memoryVaultOpenState.collectAsState()
            val assistantState by coordinator.state.collectAsState()
            val learningState by coordinator.learningEngine.activity.collectAsState()
            val voiceState by voiceController.state.collectAsState()
            val availableLocalVoices by voiceController.availableLocalVoices.collectAsState()
            val localStatus by localEngine.status.collectAsState()
            val downloadState by modelDownloadManager.state.collectAsState()
            val installedModels by installedModelsState.collectAsState()
            val pendingVisionFile by pendingVisionFileState.collectAsState()

            val effectiveDark = isEffectiveDarkTheme(config.themeMode)

            JustinTheme(
                palette = config.themePalette,
                mode = config.themeMode
            ) {
                val cs = MaterialTheme.colorScheme
                val isLocalOfflineMode = computeIsLocalMode(config, snapshot.hasInternet)
                val engineBadge = when (config.routingMode) {
                    AiRoutingMode.LOCAL_ONLY -> "offline"
                    AiRoutingMode.CLOUD_ONLY -> "gemini"
                    AiRoutingMode.AUTO -> if (isLocalOfflineMode) "offline" else "gemini"
                }

                LaunchedEffect(config, snapshot.isCharging, effectiveDark) {
                    applyWindowBehavior(config, snapshot, effectiveDark)
                    if (config.shakeForSettings) shakeDetector.start() else shakeDetector.stop()
                }

                // Smart dedicated-device auto-preload: keep offline model warm in RAM when offline or in LOCAL_ONLY mode
                LaunchedEffect(
                    isLocalOfflineMode,
                    config.autoPreloadLocalModel,
                    config.localModelPath,
                    config.acceleratorMode
                ) {
                    if (isLocalOfflineMode &&
                        config.autoPreloadLocalModel &&
                        config.localModelPath.isNotBlank() &&
                        File(config.localModelPath).exists() &&
                        !localStatus.isLoaded &&
                        !localStatus.isLoading
                    ) {
                        delay(800L)
                        val file = File(config.localModelPath)
                        val cap = com.rabbitos3.launcher.ai.LocalModelRouter.classify(file)
                        val sysPrompt = withContext(Dispatchers.IO) {
                            memoryDb.buildStableOfflineSystemPrompt()
                        }
                        localEngine.ensureLoaded(
                            modelPath = config.localModelPath,
                            acceleratorMode = config.acceleratorMode,
                            stableSystemInstruction = sysPrompt,
                            supportsVision = cap.supportsVision,
                            tierLabel = cap.tier.label
                        )
                    }
                }

                // Periodic telemetry + autonomous background web learning while idle on Wi-Fi
                LaunchedEffect(settingsOpen, snapshot.hasInternet, config.autoLearnOfflineKnowledge) {
                    val intervalMs = if (settingsOpen) 2_500L else 15_000L
                    while (true) {
                        refreshSnapshot()
                        if (snapshot.hasInternet && config.autoLearnOfflineKnowledge) {
                            coordinator.runSilentIdleResearchIfDue(hasInternet = true)
                        }
                        delay(intervalMs)
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(cs.background)
                ) {
                    // NOTE: No outer imePadding() here—AssistantWorkspace handles IME+NavBar union cleanly
                    // so the chat list always scrolls smoothly right above the keyboard without double-padding!
                    Column(
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (config.showStatusBar) {
                            JustinStatusBar(
                                snapshot = snapshot,
                                engineBadgeText = engineBadge,
                                isLocalOfflineMode = isLocalOfflineMode,
                                isBusy = assistantState.isThinking || localStatus.isLoading || voiceState.isListening || learningState.isActive,
                                totalKnowledgeCount = assistantState.memories.size + assistantState.knowledge.size + assistantState.thoughts.count { !it.done },
                                onCycleRoutingMode = {
                                    systemController.vibrateTick(config.hapticsEnabled)
                                    val next = when (config.routingMode) {
                                        AiRoutingMode.AUTO -> AiRoutingMode.LOCAL_ONLY
                                        AiRoutingMode.LOCAL_ONLY -> AiRoutingMode.CLOUD_ONLY
                                        AiRoutingMode.CLOUD_ONLY -> AiRoutingMode.AUTO
                                    }
                                    launcherPrefs.update { it.copy(routingMode = next) }
                                    Toast.makeText(
                                        this@MainActivity,
                                        "Modo: ${next.label.uppercase()}",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                onOpenMemoryVault = {
                                    systemController.vibrateTick(config.hapticsEnabled)
                                    memoryVaultOpenState.value = true
                                },
                                onOpenSettings = {
                                    systemController.vibrateTick(config.hapticsEnabled)
                                    refreshSnapshot()
                                    refreshInstalledModels()
                                    settingsOpenState.value = true
                                }
                            )
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .let { base ->
                                    if (!config.showStatusBar) base.safeTopAndCutoutPadding() else base
                                }
                        ) {
                            AssistantWorkspace(
                                uiState = assistantState,
                                learningState = learningState,
                                voiceState = voiceState,
                                localStatus = localStatus,
                                config = config,
                                isOnline = snapshot.hasInternet,
                                isLocalOfflineMode = isLocalOfflineMode,
                                pendingImageFile = pendingVisionFile,
                                onSendMessage = { text -> handleSendMessage(text) },
                                onToggleVoicePtt = { toggleVoicePtt() },
                                onStopAll = {
                                    systemController.vibrateTick(config.hapticsEnabled)
                                    voiceController.stopListening()
                                    coordinator.cancelGeneration()
                                },
                                onCaptureVisionPhoto = { launchVisionCamera() },
                                onClearPendingPhoto = { pendingVisionFileState.value = null },
                                onDismissError = { coordinator.dismissError() },
                                onOpenMemoryVault = {
                                    systemController.vibrateTick(config.hapticsEnabled)
                                    memoryVaultOpenState.value = true
                                },
                                onOpenSettings = {
                                    systemController.vibrateTick(config.hapticsEnabled)
                                    refreshSnapshot()
                                    refreshInstalledModels()
                                    settingsOpenState.value = true
                                }
                            )

                            if (!config.showStatusBar) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(24.dp)
                                        .align(Alignment.TopCenter)
                                        .pointerInput(Unit) {
                                            var dragAccumulated = 0f
                                            detectVerticalDragGestures(
                                                onDragStart = { dragAccumulated = 0f },
                                                onVerticalDrag = { _, dragAmount ->
                                                    dragAccumulated += dragAmount
                                                    if (dragAccumulated > 36f) {
                                                        dragAccumulated = -9999f
                                                        refreshSnapshot()
                                                        settingsOpenState.value = true
                                                    }
                                                }
                                            )
                                        }
                                )
                            }
                        }
                    }

                    // Justin's Mind Overlay (Thoughts, Advice, Living Portrait, Offline Web Research, Memories, Gemini Context)
                    AnimatedVisibility(
                        visible = memoryOpen,
                        enter = fadeIn() + slideInVertically(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioLowBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            ),
                            initialOffsetY = { it / 10 }
                        ),
                        exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 10 })
                    ) {
                        MemoryVaultOverlay(
                            activeContext = assistantState.activeContext,
                            geminiContext = assistantState.geminiContext,
                            livingPortrait = assistantState.livingPortrait,
                            dailyAdvice = assistantState.dailyAdvice,
                            thoughts = assistantState.thoughts,
                            memories = assistantState.memories,
                            knowledge = assistantState.knowledge,
                            anticipatedTopics = assistantState.anticipatedTopics,
                            studyTopics = config.studyTopics,
                            isDistillingKnowledge = assistantState.isDistillingKnowledge || learningState.isActive,
                            isOnline = snapshot.hasInternet,
                            onClearActiveContext = { coordinator.clearActiveContext() },
                            onSaveGeminiContext = { coordinator.updateGeminiContext(it) },
                            onAddThought = { type, content -> coordinator.addManualThought(type, content) },
                            onToggleThoughtDone = { id, done -> coordinator.toggleThoughtDone(id, done) },
                            onDeleteThought = { coordinator.deleteThought(it) },
                            onRefreshAdvice = { done -> coordinator.refreshPersonalAdvice(snapshot.hasInternet, done) },
                            onAddMemory = { fact, cat -> coordinator.addManualMemory(fact, cat) },
                            onDeleteMemory = { coordinator.deleteMemory(it) },
                            onDeleteKnowledge = { coordinator.deleteKnowledge(it) },
                            onStudyTopicsNow = { topics, done ->
                                coordinator.studyTopicsForOffline(topics, snapshot.hasInternet, done)
                            },
                            onExportJson = { coordinator.exportMemoryJson() },
                            onImportRaw = { raw, done -> coordinator.importMemoryOrGeminiInfo(raw, done) },
                            onClose = { memoryVaultOpenState.value = false }
                        )
                    }

                    // Justin Material 3 Expressive Settings Overlay
                    AnimatedVisibility(
                        visible = settingsOpen,
                        enter = fadeIn() + slideInVertically(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioLowBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            ),
                            initialOffsetY = { -it / 10 }
                        ),
                        exit = fadeOut() + slideOutVertically(targetOffsetY = { -it / 10 })
                    ) {
                        JustinSettingsOverlay(
                            activity = this@MainActivity,
                            snapshot = snapshot,
                            config = config,
                            hardwareProfile = localEngine.hardwareProfile,
                            voiceState = voiceState,
                            availableLocalVoices = availableLocalVoices,
                            localStatus = localStatus,
                            downloadState = downloadState,
                            installedModels = installedModels,
                            memoryCount = assistantState.memories.size,
                            knowledgeCount = assistantState.knowledge.size,
                            systemController = systemController,
                            onUpdateConfig = { launcherPrefs.update(it) },
                            onRefreshSnapshot = {
                                refreshSnapshot()
                                voiceController.refreshLocalVoices()
                            },
                            onRequestRuntimePermissions = { requestAllHardwarePermissions() },
                            onOpenMemoryVault = { memoryVaultOpenState.value = true },
                            onDownloadPreset = { preset -> downloadOfflinePreset(preset) },
                            onCancelDownload = { modelDownloadManager.cancelDownload() },
                            onImportLocalModelFile = { importModelLauncher.launch(arrayOf("*/*")) },
                            onSelectLocalModel = { file ->
                                launcherPrefs.update { it.copy(localModelPath = file.absolutePath) }
                            },
                            onDeleteLocalModel = { file ->
                                lifecycleScope.launch {
                                    if (config.localModelPath == file.absolutePath) {
                                        localEngine.unload()
                                        launcherPrefs.update { it.copy(localModelPath = "") }
                                    }
                                    modelDownloadManager.deleteModel(file)
                                    refreshInstalledModels()
                                }
                            },
                            onPreloadLocalModel = {
                                lifecycleScope.launch {
                                    val cfg = launcherPrefs.config.value
                                    val file = File(cfg.localModelPath)
                                    val cap = com.rabbitos3.launcher.ai.LocalModelRouter.classify(file)
                                    val sysPrompt = withContext(Dispatchers.IO) {
                                        memoryDb.buildStableOfflineSystemPrompt()
                                    }
                                    localEngine.ensureLoaded(
                                        modelPath = cfg.localModelPath,
                                        acceleratorMode = cfg.acceleratorMode,
                                        stableSystemInstruction = sysPrompt,
                                        supportsVision = cap.supportsVision,
                                        tierLabel = cap.tier.label
                                    )
                                }
                            },
                            onUnloadLocalModel = {
                                lifecycleScope.launch { localEngine.unload() }
                            },
                            onPreviewVoice = { forceLocal ->
                                voiceController.previewVoice(
                                    config = launcherPrefs.config.value,
                                    hasInternet = snapshotState.value.hasInternet,
                                    forceLocal = forceLocal
                                )
                            },
                            onStopVoicePreview = { voiceController.stopSpeaking() },
                            onClearChatHistory = { coordinator.clearConversationHistory() },
                            onClose = { settingsOpenState.value = false }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        settingsOpenState.value = false
        memoryVaultOpenState.value = false
    }

    override fun onResume() {
        super.onResume()
        refreshSnapshot()
        refreshInstalledModels()
        val cfg = launcherPrefs.config.value
        if (cfg.shakeForSettings) shakeDetector.start()
        if (snapshotState.value.hasInternet && cfg.autoLearnOfflineKnowledge) {
            coordinator.runSilentIdleResearchIfDue(hasInternet = true)
        }
    }

    override fun onPause() {
        super.onPause()
        shakeDetector.stop()
    }

    override fun onDestroy() {
        shakeDetector.stop()
        runCatching { connectivityManager?.unregisterNetworkCallback(networkCallback) }
        voiceController.destroy()
        localEngine.shutdown()
        super.onDestroy()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val cfg = launcherPrefs.config.value
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN &&
            cfg.volumeDownPtt &&
            !settingsOpenState.value &&
            !memoryVaultOpenState.value
        ) {
            if (event?.repeatCount == 0) {
                toggleVoicePtt()
            }
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun handleSendMessage(text: String) {
        val photo = pendingVisionFileState.value
        pendingVisionFileState.value = null
        coordinator.sendUserMessage(
            rawText = text,
            hasInternet = snapshotState.value.hasInternet,
            imageFile = photo
        )
    }

    private fun toggleVoicePtt() {
        val cfg = launcherPrefs.config.value
        systemController.vibrateTick(cfg.hapticsEnabled)

        if (!systemController.hasPermission(Manifest.permission.RECORD_AUDIO)) {
            runtimePermissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
            return
        }

        if (voiceController.state.value.isListening) {
            voiceController.stopListening()
        } else {
            val preferOffline = computeIsLocalMode(cfg, snapshotState.value.hasInternet)
            voiceController.startListening(cfg.voiceLanguage, preferOffline = preferOffline)
        }
    }

    private fun launchVisionCamera() {
        val cfg = launcherPrefs.config.value
        systemController.vibrateTick(cfg.hapticsEnabled)

        if (!systemController.hasPermission(Manifest.permission.CAMERA)) {
            runtimePermissionLauncher.launch(arrayOf(Manifest.permission.CAMERA))
            return
        }

        runCatching {
            val dir = File(cacheDir, "captures").apply { mkdirs() }
            val photoFile = File(dir, "vision_${System.currentTimeMillis()}.jpg")
            activeCameraFile = photoFile
            val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", photoFile)
            captureVisionLauncher.launch(uri)
        }.onFailure {
            Toast.makeText(this, "Cámara no disponible", Toast.LENGTH_SHORT).show()
        }
    }

    private fun downloadOfflinePreset(preset: OfflineModelPreset) {
        lifecycleScope.launch {
            val res = modelDownloadManager.downloadModel(preset, launcherPrefs.config.value.hfToken)
            res.onSuccess { file ->
                launcherPrefs.update { it.copy(localModelPath = file.absolutePath) }
                refreshInstalledModels()
                Toast.makeText(this@MainActivity, "${preset.name} listo offline", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun refreshInstalledModels() {
        val models = modelDownloadManager.listInstalledModels()
        installedModelsState.value = models
        val currentPath = launcherPrefs.config.value.localModelPath
        if ((currentPath.isBlank() || !File(currentPath).exists()) && models.isNotEmpty()) {
            launcherPrefs.update { it.copy(localModelPath = models.first().absolutePath) }
        }
    }

    private fun computeIsLocalMode(config: LauncherConfig, hasInternet: Boolean): Boolean =
        when (config.routingMode) {
            AiRoutingMode.LOCAL_ONLY -> true
            AiRoutingMode.CLOUD_ONLY -> false
            AiRoutingMode.AUTO -> !(hasInternet && config.geminiApiKey.isNotBlank())
        }

    private fun refreshSnapshot() {
        snapshotState.value = systemController.captureSnapshot()
    }

    private fun applyWindowBehavior(
        config: LauncherConfig,
        snapshot: DeviceSnapshot,
        isDark: Boolean
    ) {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.isAppearanceLightStatusBars = !isDark
        controller.isAppearanceLightNavigationBars = !isDark

        if (config.immersiveMode) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }

        if (config.dockedKeepAwake && snapshot.isCharging) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun requestAllHardwarePermissions() {
        val perms = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.CAMERA)
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_CONNECT)
            }
        }.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }

        if (perms.isNotEmpty()) {
            runtimePermissionLauncher.launch(perms.toTypedArray())
        } else {
            systemController.openAppDetails(this)
        }
    }

    private fun resolveDisplayName(uri: Uri): String {
        val cursor = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        cursor?.use { c ->
            if (c.moveToFirst()) return c.getString(0).orEmpty()
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "offline_model.litertlm"
    }

    private fun compressVisionImage(source: File): File = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(source.absolutePath, bounds)
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
        val sampleSize = (maxDim / 1024).coerceAtLeast(1)

        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val bmp = BitmapFactory.decodeFile(source.absolutePath, opts) ?: return source
        val out = File(source.parentFile, "vision_opt_${System.currentTimeMillis()}.jpg")
        FileOutputStream(out).use { fos ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 82, fos)
        }
        bmp.recycle()
        source.delete()
        out
    }.getOrDefault(source)
}
