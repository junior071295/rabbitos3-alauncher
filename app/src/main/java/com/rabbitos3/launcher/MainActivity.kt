package com.rabbitos3.launcher

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Message
import android.provider.MediaStore
import android.view.KeyEvent
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.rabbitos3.launcher.data.DeviceSnapshot
import com.rabbitos3.launcher.data.LauncherConfig
import com.rabbitos3.launcher.data.LauncherPrefs
import com.rabbitos3.launcher.data.SystemController
import com.rabbitos3.launcher.sensor.ShakeDetector
import com.rabbitos3.launcher.ui.components.OfflineOverlay
import com.rabbitos3.launcher.ui.components.RabbitStatusBar
import com.rabbitos3.launcher.ui.settings.RabbitSettingsOverlay
import com.rabbitos3.launcher.ui.theme.RabbitColors
import com.rabbitos3.launcher.ui.theme.RabbitOS3Theme
import com.rabbitos3.launcher.ui.webview.Os3WebCallbacks
import com.rabbitos3.launcher.ui.webview.Os3WebViewFactory
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

class MainActivity : ComponentActivity() {

    private lateinit var launcherPrefs: LauncherPrefs
    private lateinit var systemController: SystemController
    private lateinit var shakeDetector: ShakeDetector

    private var mainWebView: WebView? = null
    private val popupWebViewState = MutableStateFlow<WebView?>(null)

    private val snapshotState = MutableStateFlow(DeviceSnapshot())
    private val settingsOpenState = MutableStateFlow(false)
    private val isLoadingState = MutableStateFlow(true)
    private val loadProgressState = MutableStateFlow(0)
    private val mainFrameErrorState = MutableStateFlow<String?>(null)

    private var pendingWebPermission: PermissionRequest? = null
    private var fileChooserCallback: ValueCallback<Array<Uri>>? = null
    private var pendingCameraUri: Uri? = null

    private var lastLoadedUrl: String? = null
    private var lastDesktopUa: Boolean = false
    private var lastVolDownPressMs: Long = 0L

    private var connectivityManager: ConnectivityManager? = null
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            runOnUiThread {
                refreshSnapshot()
                if (mainFrameErrorState.value != null) {
                    mainFrameErrorState.value = null
                    mainWebView?.reload()
                }
            }
        }

        override fun onLost(network: Network) {
            runOnUiThread { refreshSnapshot() }
        }
    }

    private val runtimePermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
            refreshSnapshot()
            val pending = pendingWebPermission
            pendingWebPermission = null
            if (pending != null) {
                val grantedResources = pending.resources.filter { res ->
                    when (res) {
                        PermissionRequest.RESOURCE_AUDIO_CAPTURE ->
                            results[Manifest.permission.RECORD_AUDIO] == true ||
                                systemController.hasPermission(Manifest.permission.RECORD_AUDIO)
                        PermissionRequest.RESOURCE_VIDEO_CAPTURE ->
                            results[Manifest.permission.CAMERA] == true ||
                                systemController.hasPermission(Manifest.permission.CAMERA)
                        else -> true
                    }
                }
                if (grantedResources.isNotEmpty()) {
                    pending.grant(grantedResources.toTypedArray())
                } else {
                    pending.deny()
                }
            }
        }

    private val fileChooserLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val callback = fileChooserCallback
            fileChooserCallback = null
            val cameraUri = pendingCameraUri
            pendingCameraUri = null

            if (callback == null) return@registerForActivityResult
            if (result.resultCode != Activity.RESULT_OK) {
                callback.onReceiveValue(null)
                return@registerForActivityResult
            }

            val data = result.data
            val uris: Array<Uri>? = when {
                data?.clipData != null -> {
                    val clip = data.clipData!!
                    Array(clip.itemCount) { i -> clip.getItemAt(i).uri }
                }
                data?.data != null -> arrayOf(data.data!!)
                cameraUri != null -> arrayOf(cameraUri)
                else -> null
            }
            callback.onReceiveValue(uris)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        launcherPrefs = LauncherPrefs(this)
        systemController = SystemController(this)
        shakeDetector = ShakeDetector(this) {
            if (launcherPrefs.config.value.shakeForSettings) {
                systemController.vibrateTick(launcherPrefs.config.value.hapticsEnabled)
                settingsOpenState.value = !settingsOpenState.value
                if (settingsOpenState.value) refreshSnapshot()
            }
        }

        connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        runCatching { connectivityManager?.registerDefaultNetworkCallback(networkCallback) }

        val initialConfig = launcherPrefs.config.value
        lastDesktopUa = initialConfig.desktopUserAgent
        lastLoadedUrl = initialConfig.os3Url

        mainWebView = Os3WebViewFactory.createMainWebView(
            context = this,
            desktopMode = initialConfig.desktopUserAgent,
            callbacks = Os3WebCallbacks(
                onLoadingChanged = { isLoadingState.value = it },
                onProgressChanged = { loadProgressState.value = it },
                onMainFrameError = { mainFrameErrorState.value = it },
                onPermissionRequest = { req -> handleWebPermissionRequest(req) },
                onFileChooser = { cb, params -> handleFileChooser(cb, params) },
                onOpenPopup = { msg -> openPopupWebView(msg) },
                onClosePopup = { closePopupWebView() }
            )
        ).also { it.loadUrl(initialConfig.os3Url) }

        refreshSnapshot()
        applyWindowBehavior(initialConfig, snapshotState.value)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    settingsOpenState.value -> settingsOpenState.value = false
                    popupWebViewState.value != null -> closePopupWebView()
                    mainWebView?.canGoBack() == true -> mainWebView?.goBack()
                    // Home launcher: absorb back press so we stay dedicated to rabbit OS3
                }
            }
        })

        setContent {
            RabbitOS3Theme {
                val config by launcherPrefs.config.collectAsState()
                val snapshot by snapshotState.collectAsState()
                val settingsOpen by settingsOpenState.collectAsState()
                val isLoading by isLoadingState.collectAsState()
                val loadProgress by loadProgressState.collectAsState()
                val mainError by mainFrameErrorState.collectAsState()
                val popupWebView by popupWebViewState.collectAsState()

                // React to config & charging changes for window flags / URL / UA
                LaunchedEffect(config, snapshot.isCharging) {
                    applyWindowBehavior(config, snapshot)
                    val wv = mainWebView ?: return@LaunchedEffect
                    if (config.desktopUserAgent != lastDesktopUa) {
                        lastDesktopUa = config.desktopUserAgent
                        Os3WebViewFactory.applySettings(wv, config.desktopUserAgent)
                        wv.reload()
                    }
                    if (config.os3Url != lastLoadedUrl) {
                        lastLoadedUrl = config.os3Url
                        wv.loadUrl(config.os3Url)
                    }
                    if (config.shakeForSettings) {
                        shakeDetector.start()
                    } else {
                        shakeDetector.stop()
                    }
                }

                // Periodic lightweight hardware telemetry refresh while foregrounded
                LaunchedEffect(settingsOpen) {
                    val intervalMs = if (settingsOpen) 2_500L else 12_000L
                    while (true) {
                        refreshSnapshot()
                        delay(intervalMs)
                    }
                }

                LauncherRoot(
                    activity = this@MainActivity,
                    webView = mainWebView!!,
                    popupWebView = popupWebView,
                    config = config,
                    snapshot = snapshot,
                    settingsOpen = settingsOpen,
                    isLoading = isLoading,
                    loadProgress = loadProgress,
                    mainError = mainError,
                    systemController = systemController,
                    onOpenSettings = {
                        systemController.vibrateTick(config.hapticsEnabled)
                        refreshSnapshot()
                        settingsOpenState.value = true
                    },
                    onCloseSettings = { settingsOpenState.value = false },
                    onClosePopup = { closePopupWebView() },
                    onUpdateConfig = { launcherPrefs.update(it) },
                    onRefreshSnapshot = { refreshSnapshot() },
                    onRequestRuntimePermissions = { requestAllHardwarePermissions() },
                    onReloadOs3 = {
                        mainFrameErrorState.value = null
                        mainWebView?.reload()
                    },
                    onClearCache = {
                        mainFrameErrorState.value = null
                        mainWebView?.let { Os3WebViewFactory.clearCacheOnly(it) }
                    },
                    onResetSession = {
                        mainFrameErrorState.value = null
                        mainWebView?.let {
                            Os3WebViewFactory.resetSessionAndReload(it, launcherPrefs.config.value.os3Url)
                        }
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Pressing Home returns cleanly to OS3 from Settings
        if (settingsOpenState.value) {
            settingsOpenState.value = false
        }
    }

    override fun onResume() {
        super.onResume()
        mainWebView?.onResume()
        refreshSnapshot()
        val cfg = launcherPrefs.config.value
        applyWindowBehavior(cfg, snapshotState.value)
        if (cfg.shakeForSettings) {
            shakeDetector.start()
        }
    }

    override fun onPause() {
        super.onPause()
        shakeDetector.stop()
        CookieManager.getInstance().flush()
        mainWebView?.onPause()
    }

    override fun onDestroy() {
        shakeDetector.stop()
        runCatching { connectivityManager?.unregisterNetworkCallback(networkCallback) }
        closePopupWebView()
        mainWebView?.destroy()
        mainWebView = null
        super.onDestroy()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val cfg = launcherPrefs.config.value
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN && cfg.volumeDownQuickSettings) {
            val now = System.currentTimeMillis()
            if (now - lastVolDownPressMs < 400L) {
                lastVolDownPressMs = 0L
                systemController.vibrateTick(cfg.hapticsEnabled)
                settingsOpenState.value = !settingsOpenState.value
                if (settingsOpenState.value) refreshSnapshot()
                return true
            }
            lastVolDownPressMs = now
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun refreshSnapshot() {
        snapshotState.value = systemController.captureSnapshot()
    }

    private fun applyWindowBehavior(config: LauncherConfig, snapshot: DeviceSnapshot) {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false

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

    private fun handleWebPermissionRequest(request: PermissionRequest) {
        runOnUiThread {
            val needed = mutableListOf<String>()
            if (PermissionRequest.RESOURCE_AUDIO_CAPTURE in request.resources &&
                !systemController.hasPermission(Manifest.permission.RECORD_AUDIO)
            ) {
                needed.add(Manifest.permission.RECORD_AUDIO)
            }
            if (PermissionRequest.RESOURCE_VIDEO_CAPTURE in request.resources &&
                !systemController.hasPermission(Manifest.permission.CAMERA)
            ) {
                needed.add(Manifest.permission.CAMERA)
            }

            if (needed.isEmpty()) {
                request.grant(request.resources)
            } else {
                pendingWebPermission?.deny()
                pendingWebPermission = request
                runtimePermissionLauncher.launch(needed.toTypedArray())
            }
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

    private fun handleFileChooser(
        callback: ValueCallback<Array<Uri>>,
        params: WebChromeClient.FileChooserParams
    ): Boolean {
        fileChooserCallback?.onReceiveValue(null)
        fileChooserCallback = callback

        val contentIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = params.acceptTypes.firstOrNull()?.takeIf { it.isNotBlank() } ?: "*/*"
            putExtra(
                Intent.EXTRA_ALLOW_MULTIPLE,
                params.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
            )
        }

        val initialIntents = mutableListOf<Intent>()
        if (systemController.hasPermission(Manifest.permission.CAMERA)) {
            runCatching {
                val capturesDir = File(cacheDir, "captures").apply { mkdirs() }
                val photoFile = File(capturesDir, "os3_${System.currentTimeMillis()}.jpg")
                val photoUri = FileProvider.getUriForFile(
                    this,
                    "${packageName}.fileprovider",
                    photoFile
                )
                pendingCameraUri = photoUri
                initialIntents.add(
                    Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                        putExtra(MediaStore.EXTRA_OUTPUT, photoUri)
                        addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                    }
                )
            }
        }

        val chooser = Intent.createChooser(contentIntent, "Attach to rabbit OS3").apply {
            if (initialIntents.isNotEmpty()) {
                putExtra(Intent.EXTRA_INITIAL_INTENTS, initialIntents.toTypedArray())
            }
        }

        return runCatching {
            fileChooserLauncher.launch(chooser)
            true
        }.getOrElse {
            fileChooserCallback = null
            pendingCameraUri = null
            false
        }
    }

    private fun openPopupWebView(resultMsg: Message) {
        closePopupWebView()
        val popup = Os3WebViewFactory.createPopupWebView(
            context = this,
            desktopMode = launcherPrefs.config.value.desktopUserAgent,
            onClose = { closePopupWebView() }
        )
        popupWebViewState.value = popup
        val transport = resultMsg.obj as? WebView.WebViewTransport
        transport?.webView = popup
        resultMsg.sendToTarget()
    }

    private fun closePopupWebView() {
        val current = popupWebViewState.value ?: return
        popupWebViewState.value = null
        current.destroy()
        CookieManager.getInstance().flush()
    }
}

@Composable
private fun LauncherRoot(
    activity: Activity,
    webView: WebView,
    popupWebView: WebView?,
    config: LauncherConfig,
    snapshot: DeviceSnapshot,
    settingsOpen: Boolean,
    isLoading: Boolean,
    loadProgress: Int,
    mainError: String?,
    systemController: SystemController,
    onOpenSettings: () -> Unit,
    onCloseSettings: () -> Unit,
    onClosePopup: () -> Unit,
    onUpdateConfig: ((LauncherConfig) -> LauncherConfig) -> Unit,
    onRefreshSnapshot: () -> Unit,
    onRequestRuntimePermissions: () -> Unit,
    onReloadOs3: () -> Unit,
    onClearCache: () -> Unit,
    onResetSession: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(RabbitColors.Black)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
        ) {
            if (config.showStatusBar) {
                RabbitStatusBar(
                    snapshot = snapshot,
                    isLoading = isLoading,
                    isOnline = snapshot.hasInternet && mainError == null,
                    onOpenSettings = onOpenSettings,
                    onReloadOs3 = onReloadOs3
                )
            }

            if (isLoading && loadProgress in 1..99) {
                LinearProgressIndicator(
                    progress = { loadProgress / 100f },
                    color = RabbitColors.Orange,
                    trackColor = RabbitColors.Black,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                AndroidView(
                    factory = { webView },
                    modifier = Modifier.fillMaxSize()
                )

                // Invisible top pull-down handle when status bar is hidden so user can always reach settings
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
                                            onOpenSettings()
                                        }
                                    }
                                )
                            }
                    )
                }

                if (mainError != null) {
                    OfflineOverlay(
                        errorMessage = mainError,
                        onOpenWifi = { systemController.openWifiPanel(activity) },
                        onOpenSettings = onOpenSettings,
                        onRetry = onReloadOs3
                    )
                }
            }
        }

        // Auth0 / OAuth popup WebView modal if OS3 spawns a sign-in window
        if (popupWebView != null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(RabbitColors.Black)
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "os3 sign-in",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = RabbitColors.TextPrimary
                    )
                    Spacer(Modifier.weight(1f))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = RabbitColors.SurfaceElevated,
                        onClick = onClosePopup
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = RabbitColors.Orange,
                            modifier = Modifier
                                .padding(6.dp)
                                .size(16.dp)
                        )
                    }
                }
                AndroidView(
                    factory = { popupWebView },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            }
        }

        // Coherent Rabbit r1 Settings Overlay
        AnimatedVisibility(
            visible = settingsOpen,
            enter = fadeIn() + slideInVertically(initialOffsetY = { -it / 8 }),
            exit = fadeOut() + slideOutVertically(targetOffsetY = { -it / 8 })
        ) {
            RabbitSettingsOverlay(
                activity = activity,
                snapshot = snapshot,
                config = config,
                systemController = systemController,
                onUpdateConfig = onUpdateConfig,
                onRefreshSnapshot = onRefreshSnapshot,
                onRequestRuntimePermissions = onRequestRuntimePermissions,
                onReloadOs3 = onReloadOs3,
                onClearCache = onClearCache,
                onResetSession = onResetSession,
                onClose = onCloseSettings
            )
        }
    }
}
