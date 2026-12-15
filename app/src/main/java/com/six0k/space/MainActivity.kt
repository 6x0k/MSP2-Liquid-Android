package com.six0k.space

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Message
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat

/**
 * 6x0k Space — standalone MSP2 web client for Android (counterpart of the
 * iOS standalone app in ../ios).
 *
 * Loads the MSP2 web client with a desktop user agent and injects the same
 * script stack at document start:
 *   shim + bridge.js + xbhook.js + seed.js + stub.js   (document start)
 *   boot.js -> app.js                                  (native, on xbhook)
 *
 * The heavy compression/embedding the iOS dylib needs is not required here:
 * the scripts and data packs ship as APK assets.
 */
class MainActivity : Activity() {

    private lateinit var webView: WebView
    private lateinit var progressBar: ProgressBar
    private lateinit var errorLayout: LinearLayout
    private lateinit var errorText: TextView
    private lateinit var bridge: XbBridge

    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var documentStartHandler: ScriptHandler? = null

    /** Debug A/B switch: --ez noinject true loads MSP2 completely plain. */
    private var injectEnabled: Boolean = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = FrameLayout(this)
        setContentView(root)

        webView = WebView(this)
        root.addView(
            webView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        progressBar.max = 100
        progressBar.progress = 0
        val progressParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        root.addView(progressBar, progressParams)

        errorLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER
            setPadding(64, 64, 64, 64)
            visibility = View.GONE
        }
        errorText = TextView(this).apply {
            text = "Seite konnte nicht geladen werden."
            textSize = 16f
            gravity = android.view.Gravity.CENTER
        }
        errorLayout.addView(errorText)
        errorLayout.addView(
            Button(this).apply {
                text = "Erneut versuchen"
                setOnClickListener {
                    errorLayout.visibility = View.GONE
                    webView.reload()
                }
            }
        )
        root.addView(
            errorLayout,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        injectEnabled = intent?.getBooleanExtra(EXTRA_NOINJECT, false) != true

        bridge = XbBridge(this, webView)

        configureWebView()
        registerDocumentStartScripts()
        setupDownloadHandling()

        val homeUrl = intent?.getStringExtra(EXTRA_URL)?.takeIf { it.isNotBlank() } ?: HOME_URL
        webView.loadUrl(homeUrl)
    }

    private fun configureWebView() {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            @Suppress("DEPRECATION")
            databaseEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            // Desktop Chrome UA: MSP2 then serves the full web client (the one
            // the extension targets) instead of a mobile/"get the app" page.
            userAgentString = DESKTOP_USER_AGENT
            mediaPlaybackRequiresUserGesture = false
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportZoom(true)
        }

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progressBar.progress = newProgress
                progressBar.visibility = if (newProgress >= 100) View.GONE else View.VISIBLE
            }

            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: WebChromeClient.FileChooserParams?
            ): Boolean {
                this@MainActivity.filePathCallback?.onReceiveValue(null)
                this@MainActivity.filePathCallback = filePathCallback

                val acceptTypes = fileChooserParams?.acceptTypes?.filter { it.isNotBlank() }
                val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = acceptTypes?.firstOrNull() ?: "*/*"
                    if (acceptTypes != null && acceptTypes.size > 1) {
                        putExtra(Intent.EXTRA_MIME_TYPES, acceptTypes.toTypedArray())
                    }
                    // FileChooserParams has no allowMultiple getter; multiple
                    // selection is expressed via MODE_OPEN_MULTIPLE.
                    putExtra(
                        Intent.EXTRA_ALLOW_MULTIPLE,
                        fileChooserParams?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
                    )
                }
                return try {
                    startActivityForResult(intent, REQUEST_FILE_CHOOSER)
                    true
                } catch (e: Exception) {
                    Log.e(TAG, "no file picker available", e)
                    this@MainActivity.filePathCallback = null
                    false
                }
            }

            // Popups (window.open): load the target in the main web view.
            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                val popup = WebView(this@MainActivity)
                popup.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): Boolean {
                        val url = request?.url?.toString() ?: return true
                        try {
                            view?.destroy()
                        } catch (e: Exception) {
                            // already gone
                        }
                        this@MainActivity.webView.loadUrl(url)
                        return true
                    }
                }
                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                transport.webView = popup
                resultMsg.sendToTarget()
                return true
            }

            override fun onJsAlert(
                view: WebView?,
                url: String?,
                message: String?,
                result: JsResult?
            ): Boolean {
                AlertDialog.Builder(this@MainActivity)
                    .setMessage(message ?: "")
                    .setPositiveButton("OK") { _, _ -> result?.confirm() }
                    .setOnCancelListener { result?.cancel() }
                    .show()
                return true
            }

            override fun onJsConfirm(
                view: WebView?,
                url: String?,
                message: String?,
                result: JsResult?
            ): Boolean {
                AlertDialog.Builder(this@MainActivity)
                    .setMessage(message ?: "")
                    .setPositiveButton("OK") { _, _ -> result?.confirm() }
                    .setNegativeButton("Abbrechen") { _, _ -> result?.cancel() }
                    .setOnCancelListener { result?.cancel() }
                    .show()
                return true
            }

            override fun onJsPrompt(
                view: WebView?,
                url: String?,
                message: String?,
                defaultValue: String?,
                result: JsPromptResult?
            ): Boolean {
                val input = EditText(this@MainActivity).apply { setText(defaultValue ?: "") }
                AlertDialog.Builder(this@MainActivity)
                    .setMessage(message ?: "")
                    .setView(input)
                    .setPositiveButton("OK") { _, _ -> result?.confirm(input.text.toString()) }
                    .setNegativeButton("Abbrechen") { _, _ -> result?.cancel() }
                    .setOnCancelListener { result?.cancel() }
                    .show()
                return true
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val url = request?.url ?: return false
                val scheme = url.scheme?.lowercase()
                return when (scheme) {
                    "http", "https", "about", "data", "blob", null -> false
                    else -> {
                        // intent://, tel:, mailto:, market://, … go to the OS.
                        try {
                            startActivity(Intent(Intent.ACTION_VIEW, url))
                        } catch (e: Exception) {
                            Log.i(TAG, "no handler for $url", e)
                        }
                        true
                    }
                }
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                errorLayout.visibility = View.GONE
                if (injectEnabled) bridge.injectDocumentStartFallback(url)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                // The onPageStarted evaluate can still land in the OLD document
                // (WebView starts the load before JS reaches the new one), which
                // wipes bridge/xbhook/stub. Probe after commit and re-inject
                // when the stub is gone — without it the login token is never
                // sniffed and the panel stays OFFLINE.
                if (injectEnabled) bridge.recheckInjection(url)
            }

            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                // The one place where Android can see the game's auth traffic
                // even when it is issued from a JS realm our page hooks do not
                // cover (Unity networking): WebView hands us the request
                // headers here. Grab the Bearer token and hand it to the
                // bridge — that is what finally makes the panel LIVE.
                if (injectEnabled && request != null) {
                    val u = request.url?.toString().orEmpty()
                    // Only API/auth traffic can carry a Bearer token — skip the
                    // header lookup for images, wasm, fonts, etc.
                    val apiCall = u.contains("mspapis.com", ignoreCase = true) ||
                        (u.isNotEmpty() && AUTH_URL_RE.containsMatchIn(u))
                    val headers = if (apiCall) {
                        try {
                            request.requestHeaders
                        } catch (e: Exception) {
                            null
                        }
                    } else {
                        null
                    }
                    val auth = headers?.let { h ->
                        h["Authorization"] ?: h["authorization"] ?: h.entries
                            .firstOrNull { it.key.equals("authorization", true) }?.value
                    }
                    val bearer = auth
                        ?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }
                        ?.substring(7)
                        ?.trim()
                    if (!bearer.isNullOrEmpty() && bearer.length >= 20) {
                        bridge.captureToken(bearer, "")
                    }
                    // Visibility for the auth flow: which endpoint does the
                    // game call? Only auth-ish URLs, only host+path, never
                    // query values or header contents.
                    if (u.isNotEmpty() && AUTH_URL_RE.containsMatchIn(u)) {
                        Log.i(
                            TAG,
                            "net ${request.method} ${u.substringBefore('?').take(160)} " +
                                "bearer=${if (bearer.isNullOrEmpty()) "no" else "yes"}"
                        )
                    }
                }
                return null
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                // Only surface main-frame failures; subresource errors (images
                // etc.) must not blank the tool.
                if (request?.isForMainFrame == true && view?.url == request.url.toString()) {
                    Log.e(TAG, "page error ${error?.errorCode}: ${error?.description} (${request.url})")
                    errorText.text = "Seite konnte nicht geladen werden.\n${error?.description ?: ""}"
                    errorLayout.visibility = View.VISIBLE
                }
            }

            // NOTE: onRenderProcessGone is intentionally not overridden — the
            // API-35 stub used by AGP does not expose it to Kotlin here, and
            // the platform default (process restart) is acceptable for v1.
        }
    }

    /**
     * The Android equivalent of WKUserScript at document start. When the
     * platform WebView provider does not support it, the bridge falls back
     * to injecting the same bundle in onPageStarted.
     */
    private fun registerDocumentStartScripts() {
        if (!injectEnabled) {
            Log.i(TAG, "injection disabled via noinject extra — loading plain MSP2")
            return
        }
        webView.addJavascriptInterface(bridge, XbBridge.BRIDGE_NAME)
        try {
            // androidx.webkit 1.12 returns a ScriptHandler (not Boolean);
            // reaching this line without throwing means it was registered.
            // Providers without support throw UnsupportedOperationException.
            documentStartHandler = WebViewCompat.addDocumentStartJavaScript(
                webView,
                bridge.documentStartScript(),
                setOf(
                    "https://moviestarplanet2.com/*",
                    "https://*.moviestarplanet2.com/*"
                )
            )
            bridge.documentStartAvailable = true
            Log.i(TAG, "document-start JS registered")
        } catch (e: Exception) {
            bridge.documentStartAvailable = false
            Log.i(TAG, "document-start JS failed ($e), using fallback injection")
        }
    }

    private fun setupDownloadHandling() {
        webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            try {
                val fileName = android.webkit.URLUtil.guessFileName(url, contentDisposition, mimeType)
                val request = DownloadManager.Request(Uri.parse(url)).apply {
                    setMimeType(mimeType)
                    addRequestHeader("User-Agent", userAgent)
                    setTitle(fileName)
                    setDescription("6x0k Space download")
                    setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                    setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    allowScanningByMediaScanner()
                }
                val manager = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
                manager.enqueue(request)
                Toast.makeText(this, "Download startet: $fileName", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Log.e(TAG, "download failed for $url", e)
                Toast.makeText(this, "Download fehlgeschlagen", Toast.LENGTH_SHORT).show()
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }

    override fun onPause() {
        super.onPause()
        if (::webView.isInitialized) webView.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (::webView.isInitialized) webView.onResume()
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            try {
                documentStartHandler?.remove()
            } catch (e: Exception) {
                // already removed
            }
            documentStartHandler = null
            try {
                webView.removeJavascriptInterface(XbBridge.BRIDGE_NAME)
            } catch (e: Exception) {
                // already removed
            }
            webView.destroy()
        }
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_FILE_CHOOSER) return
        val callback = filePathCallback ?: return
        filePathCallback = null

        var results: Array<Uri>? = null
        if (resultCode == RESULT_OK) {
            val clipData = data?.clipData
            results = when {
                clipData != null -> Array(clipData.itemCount) { i -> clipData.getItemAt(i).uri }
                data?.data != null -> arrayOf(data.data!!)
                else -> null
            }
        }
        callback.onReceiveValue(results)
    }

    companion object {
        private const val TAG = "XbMain"
        private const val HOME_URL = "https://www.moviestarplanet2.com/"
        private const val EXTRA_URL = "url"
        private const val EXTRA_NOINJECT = "noinject"
        private const val REQUEST_FILE_CHOOSER = 1001

        /** Auth-related request URLs that are worth a single log line. */
        private val AUTH_URL_RE = Regex(
            "(?i)(loginidentity|connect/token|profileidentity|/logins|/auth|/session)",
            RegexOption.IGNORE_CASE
        )

        // Desktop Chrome UA: MSP2 then serves the full web client (where the
        // extension works) instead of a mobile/"get the app" page.
        private const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    }
}
