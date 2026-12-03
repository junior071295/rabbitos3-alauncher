package com.rabbitos3.launcher.ui.webview

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Message
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient

data class Os3WebCallbacks(
    val onLoadingChanged: (Boolean) -> Unit,
    val onProgressChanged: (Int) -> Unit,
    val onMainFrameError: (String?) -> Unit,
    val onPermissionRequest: (PermissionRequest) -> Unit,
    val onFileChooser: (ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams) -> Boolean,
    val onOpenPopup: (Message) -> Unit,
    val onClosePopup: () -> Unit
)

object Os3WebViewFactory {

    private const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    fun buildCleanMobileUserAgent(context: Context): String {
        val raw = WebSettings.getDefaultUserAgent(context)
        // Strip '; wv' and 'Version/4.0 ' so Auth0 / Google / Apple SSO treat it as regular Chrome
        return raw
            .replace("; wv", "")
            .replace("Version/4.0 ", "")
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun applySettings(webView: WebView, desktopMode: Boolean) {
        webView.setBackgroundColor(Color.BLACK)
        webView.overScrollMode = WebView.OVER_SCROLL_NEVER

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = true
            allowContentAccess = true
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(true)
            setGeolocationEnabled(true)
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = false
            displayZoomControls = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            cacheMode = WebSettings.LOAD_DEFAULT
            userAgentString = if (desktopMode) {
                DESKTOP_USER_AGENT
            } else {
                buildCleanMobileUserAgent(webView.context)
            }
        }

        val cookies = CookieManager.getInstance()
        cookies.setAcceptCookie(true)
        cookies.setAcceptThirdPartyCookies(webView, true)
    }

    fun createMainWebView(
        context: Context,
        desktopMode: Boolean,
        callbacks: Os3WebCallbacks
    ): WebView {
        val webView = WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        applySettings(webView, desktopMode)

        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                callbacks.onLoadingChanged(true)
                callbacks.onMainFrameError(null)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                callbacks.onLoadingChanged(false)
                CookieManager.getInstance().flush()
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                if (request?.isForMainFrame == true) {
                    callbacks.onLoadingChanged(false)
                    val desc = error?.description?.toString()?.takeIf { it.isNotBlank() }
                        ?: "unable to reach rabbit os3"
                    callbacks.onMainFrameError(desc)
                }
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val uri = request?.url ?: return false
                val scheme = uri.scheme?.lowercase() ?: return false
                // Keep all http/https flows (OS3, Auth0, OAuth providers, tunneled nodes) in-app
                return scheme != "http" && scheme != "https"
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                callbacks.onProgressChanged(newProgress)
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                if (request != null) {
                    callbacks.onPermissionRequest(request)
                }
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String?,
                callback: GeolocationPermissions.Callback?
            ) {
                val allowed = origin?.contains("rabbit.tech", ignoreCase = true) == true
                callback?.invoke(origin, allowed, false)
            }

            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                if (filePathCallback == null || fileChooserParams == null) return false
                return callbacks.onFileChooser(filePathCallback, fileChooserParams)
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                if (resultMsg != null) {
                    callbacks.onOpenPopup(resultMsg)
                    return true
                }
                return false
            }

            override fun onCloseWindow(window: WebView?) {
                callbacks.onClosePopup()
            }
        }

        return webView
    }

    fun createPopupWebView(
        context: Context,
        desktopMode: Boolean,
        onClose: () -> Unit
    ): WebView {
        val popup = WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        applySettings(popup, desktopMode)
        popup.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                CookieManager.getInstance().flush()
            }
        }
        popup.webChromeClient = object : WebChromeClient() {
            override fun onCloseWindow(window: WebView?) {
                onClose()
            }
        }
        return popup
    }

    fun clearCacheOnly(webView: WebView) {
        webView.clearCache(true)
        webView.reload()
    }

    fun resetSessionAndReload(webView: WebView, url: String) {
        CookieManager.getInstance().removeAllCookies {
            CookieManager.getInstance().flush()
        }
        WebStorage.getInstance().deleteAllData()
        webView.clearCache(true)
        webView.clearHistory()
        webView.loadUrl(url)
    }
}
