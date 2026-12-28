package com.meshconnect.link.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Message
import android.util.Log
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.meshconnect.link.BuildConfig
import com.meshconnect.link.R
import com.meshconnect.link.databinding.LinkActivityBinding
import com.meshconnect.link.entity.LinkConfiguration
import com.meshconnect.link.entity.LinkEvent
import com.meshconnect.link.utils.THEME_DARK
import com.meshconnect.link.utils.acceptsImages
import com.meshconnect.link.utils.alertDialog
import com.meshconnect.link.utils.buildOnLoadedScript
import com.meshconnect.link.utils.cameraResourcesToGrant
import com.meshconnect.link.utils.createURL
import com.meshconnect.link.utils.decodeToken
import com.meshconnect.link.utils.getParcelable
import com.meshconnect.link.utils.getThemeFromUrl
import com.meshconnect.link.utils.getThemeName
import com.meshconnect.link.utils.intent
import com.meshconnect.link.utils.isAllowedMainFrameUrl
import com.meshconnect.link.utils.isHttpsScheme
import com.meshconnect.link.utils.isSystemThemeDark
import com.meshconnect.link.utils.isTrustedLinkUrl
import com.meshconnect.link.utils.isUrlWhitelisted
import com.meshconnect.link.utils.observeEvent
import com.meshconnect.link.utils.origin
import com.meshconnect.link.utils.pageOrigin
import com.meshconnect.link.utils.resolveLanguage
import com.meshconnect.link.utils.resolveTheme
import com.meshconnect.link.utils.showToast
import com.meshconnect.link.utils.viewBinding
import com.meshconnect.link.utils.viewModel
import com.meshconnect.link.utils.windowInsetsController
import java.io.File
import java.net.URL

internal class LinkActivity : AppCompatActivity() {
    companion object {
        private const val SESSION_KEY = "link_session"
        private const val DATA = "data"
        private const val MAX_TOAST_MSG_LENGTH = 38
        private const val LEFT_ALLOWED_PAGES = "Link left the allowed pages"
        private const val CBW_HOST = "wallet.coinbase.com"
        private const val CBW_PACKAGE_NAME = "org.toshi"

        /**
         * The Intent carries only a one-time key: the configuration stays in
         * memory in [LinkSession], in the process that runs this activity (see
         * [LinkSessionProvider]), so no other Intent can supply or alter it.
         */
        fun getLinkIntent(
            activity: Context,
            config: LinkConfiguration,
        ): Intent = intent<LinkActivity>(activity).putExtra(SESSION_KEY, LinkSessionProvider.put(activity, config))

        fun getLinkResult(data: Intent?): LinkResult {
            return try {
                data?.getParcelable<LinkResult>(DATA) ?: LinkExit()
            } catch (expected: Exception) {
                LinkExit(expected.message)
            }
        }
    }

    private val binding by viewBinding(LinkActivityBinding::inflate)
    private val viewModel by viewModel<LinkViewModel>(LinkViewModel.Factory())

    // Origin of the Link URL from the token, set once it has been validated.
    private var linkOrigin: String? = null

    // The configuration from getLinkIntent, set once onCreate has taken it.
    private var config: LinkConfiguration? = null

    // KYC capture: the pending <input type="file"> callback, the photo the camera
    // is writing to, and what to do once the CAMERA permission prompt is answered.
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var captureUri: Uri? = null
    private var onCameraPermission: ((Boolean) -> Unit)? = null

    private val cameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            onCameraPermission?.also { onCameraPermission = null }?.invoke(granted)
        }

    private val takePictureLauncher =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
            val uri = captureUri?.takeIf { saved }
            captureUri = null
            deliverFiles(uri?.let { arrayOf(it) })
        }

    private val filePickerLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            deliverFiles(WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data))
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        runCatching {
            // Only an Intent from getLinkIntent in this process has a valid key. A
            // recreated activity (after process death) has none either, and its
            // single-use token would be spent anyway.
            val sessionKey = intent.getStringExtra(SESSION_KEY)
            val config = checkNotNull(LinkSession.take(sessionKey)) { LinkSession.NOT_FOUND }
            this.config = config
            val link = decodeToken(config.token)
            val language = resolveLanguage(config.language)
            val fiatCurrency = config.displayFiatCurrency
            val theme = resolveTheme(getThemeName(config.theme), this::isSystemThemeDark)
            val query = mapOf("lng" to language, "fiatCur" to fiatCurrency, "th" to theme, "platform" to "android")
            val url = createURL(link, query)
            // Check the exact string the WebView loads, whichever token branch built it,
            // and even when the domain whitelist is disabled. Never put the URL in the
            // message: it carries the link token.
            check(isTrustedLinkUrl(url.toString())) {
                "Link URL is not on a Mesh Link domain"
            }
            url
        }.onSuccess { url ->
            setContentView(binding.root)

            applyThemeFromUrl(url.toString())

            binding.back.setOnClickListener { onBack() }
            binding.close.setOnClickListener { showCloseDialog() }
            binding.toolbar.isVisible = false

            linkOrigin = url.origin()
            observeLinkEvent()
            observeThrowable()
            openWebView(url)

            WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        }.onFailure { throwable ->
            Log.e("MeshSDK", "Failed to initialize SDK", throwable)
            // A recreated activity (e.g. an unhandled configuration change) has no
            // session left, but its retained ViewModel may already hold Link's results.
            setLinkResult(throwable)
            super.finish()
        }
    }

    private fun applyThemeFromUrl(url: String) {
        val theme = getThemeFromUrl(url)
        val isDarkTheme = resolveTheme(theme, this::isSystemThemeDark) == THEME_DARK

        val topColor = getColor(if (isDarkTheme) R.color.coldGray70 else R.color.coldGray0)
        val bottomColor = getColor(if (isDarkTheme) R.color.gray80 else R.color.gray0)

        findViewById<ViewGroup>(android.R.id.content).setBackgroundColor(bottomColor)

        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.statusBarColor = topColor
        window.navigationBarColor = bottomColor

        windowInsetsController {
            isAppearanceLightNavigationBars = !isDarkTheme
            isAppearanceLightStatusBars = !isDarkTheme
        }

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
    }

    override fun onResume() {
        super.onResume()
        binding.webView.onResume()
        binding.webView.resumeTimers()
    }

    override fun onPause() {
        super.onPause()
        binding.webView.onPause()
    }

    @Deprecated("Deprecated in Java")
    @SuppressLint("MissingSuperCall")
    override fun onBackPressed() {
        onBack()
    }

    private fun onBack() {
        if (binding.webViewContainer.isVisible) {
            binding.webViewContainer.removeAllViews()
            binding.webViewContainer.visibility = ViewGroup.GONE
        } else {
            binding.webView.run {
                when {
                    canGoBack() -> evaluateJavascript("window.history.go(-1)", null)
                    else -> finish()
                }
            }
        }
    }

    private fun showCloseDialog() {
        alertDialog {
            setTitle(R.string.exitDialog_title)
            setMessage(R.string.exitDialog_message)
            setPositiveButton(R.string.exitDialog_exit) { _, _ -> finish() }
            setNegativeButton(R.string.exitDialog_cancel, null)
            setCancelable(false)
            show()
        }
    }

    private fun observeLinkEvent() {
        observeEvent(viewModel.linkEvent) { event ->
            when (event) {
                is LinkEvent.Close, LinkEvent.Done -> finish()
                is LinkEvent.ShowClose -> showCloseDialog()
                is LinkEvent.Loaded -> onLinkLoaded()
                is LinkEvent.Payload -> Unit
                is LinkEvent.TrueAuth -> {
                    showToast(R.string.integration_disabled)
                }
            }
        }
    }

    private fun onLinkLoaded() {
        val origin = linkOrigin
        // `loaded` is handled asynchronously, and later still if the activity was
        // stopped, so the main frame may have left the Link page by now. Skip it
        // then. The script checks the origin again inside the page, because the
        // page can still change before the script runs.
        if (origin != null && pageOrigin(binding.webView.url) == origin) {
            val script =
                buildOnLoadedScript(
                    version = BuildConfig.VERSION,
                    accessTokens = config?.accessTokens,
                    linkOrigin = origin,
                )
            binding.webView.evaluateJavascript(script, null)
        }
    }

    override fun finish() {
        setLinkResult(viewModel.error)
        super.finish()
    }

    override fun onDestroy() {
        // A WebView callback left unanswered blocks every later file input.
        deliverFiles(null)
        if (isFinishing) captureDir().deleteRecursively()
        super.onDestroy()
    }

    /** Runs [action] with whether the app holds CAMERA, asking the user first if needed. */
    private fun withCameraPermission(action: (Boolean) -> Unit) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            action(true)
        } else {
            // A newer request replaces an unanswered one; answer the old one with "no".
            onCameraPermission?.invoke(false)
            onCameraPermission = action
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun deliverFiles(uris: Array<Uri>?) {
        fileCallback?.onReceiveValue(uris)
        fileCallback = null
    }

    private fun captureDir() = File(cacheDir, "mesh_link_capture")

    private fun takePicture() {
        try {
            val dir = captureDir().apply { mkdirs() }
            val file = File.createTempFile("kyc_", ".jpg", dir)
            val uri = FileProvider.getUriForFile(this, "$packageName.meshlink.fileprovider", file)
            captureUri = uri
            takePictureLauncher.launch(uri)
        } catch (e: java.io.IOException) {
            // The photo file could not be created.
            Log.w("MeshSDK", "Could not open the camera", e)
            captureUri = null
            deliverFiles(null)
        } catch (e: ActivityNotFoundException) {
            // No camera app on the device.
            Log.w("MeshSDK", "Could not open the camera", e)
            captureUri = null
            deliverFiles(null)
        }
    }

    private fun openFilePicker(params: WebChromeClient.FileChooserParams) {
        try {
            filePickerLauncher.launch(params.createIntent())
        } catch (_: ActivityNotFoundException) {
            deliverFiles(null)
            showToast(R.string.not_able_to_perform)
        }
    }

    /** [LinkSuccess] with the payloads Link sent, if any; otherwise [LinkExit] with [error]. */
    private fun setLinkResult(error: Throwable?) {
        val payloads = viewModel.payloads
        if (payloads.isNotEmpty()) {
            setResult(RESULT_OK, LinkSuccess(payloads))
        } else {
            setResult(RESULT_CANCELED, LinkExit(error?.message))
        }
    }

    private fun setResult(
        resultCode: Int,
        result: LinkResult,
    ) {
        setResult(resultCode, Intent().apply { putExtra(DATA, result) })
    }

    private fun observeThrowable() {
        observeEvent(viewModel.throwable) {
            showMessage(it.message)
        }
    }

    private fun showMessage(message: String?) {
        when {
            message.isNullOrEmpty() -> Unit
            message.length <= MAX_TOAST_MSG_LENGTH -> showToast(message)
            else ->
                alertDialog {
                    setMessage(message)
                    setPositiveButton(android.R.string.ok, null)
                    setCancelable(false)
                    show()
                }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun openWebView(url: URL) {
        val disableWhiteList = config?.disableDomainWhiteList == true

        binding.webView.apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.setSupportMultipleWindows(true)
            // Without this, WebView silently drops any window.open() that isn't
            // inside a live user gesture (e.g. an auto-open fired from an async
            // event) and never even calls onCreateWindow below - so wallet
            // deep links and OAuth handoffs that should open automatically just
            // dead-end instead.
            settings.javaScriptCanOpenWindowsAutomatically = true
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            installBridge(this, url.origin())
            setBackgroundColor(Color.TRANSPARENT)
            webViewClient = WebClient(disableWhiteList, linkHost = url.host)
            webChromeClient = ChromeClient()
            loadUrl(url.toString())
        }
    }

    private fun installBridge(
        webView: WebView,
        linkOrigin: String,
    ) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            // The WebView checks the sender's origin and frame when the message is sent,
            // so only the Link page from the token can use the bridge. Link calls
            // JSBridge.postMessage when it exists, so no change is needed on the Link side.
            val rules = setOf(linkOrigin)
            WebViewCompat.addWebMessageListener(webView, JSBridge.NAME, rules) { _, message, _, isMainFrame, _ ->
                // Iframes on the Link origin can send too, so accept only the main page.
                // Read data only for string messages: getData() throws for an ArrayBuffer.
                val json = message.takeIf { isMainFrame && it.type == WebMessageCompat.TYPE_STRING }?.data
                if (json != null) {
                    viewModel.onJsonReceived(json)
                } else {
                    Log.w("MeshSDK", "Ignored a bridge message that did not come from the Link page")
                }
            }
        } else {
            // Old WebViews: the interface is on every page and frame, and can't tell
            // who called it. Calls arrive on a background thread, so check on the main
            // thread that the main frame is still on the Link page. This stops pages
            // Link navigates to; iframes inside the Link page can't be told apart here.
            val bridge = JSBridge { json -> webView.post { onLegacyBridgeMessage(webView, linkOrigin, json) } }
            webView.addJavascriptInterface(bridge, JSBridge.NAME)
        }
    }

    private fun onLegacyBridgeMessage(
        webView: WebView,
        linkOrigin: String,
        json: String,
    ) {
        if (pageOrigin(webView.url) == linkOrigin) {
            viewModel.onJsonReceived(json)
        } else {
            Log.w("MeshSDK", "Ignored a bridge message that did not come from the Link page")
        }
    }

    inner class WebClient(
        private val disableWhiteList: Boolean,
        private val linkHost: String,
    ) : WebViewClient() {
        private var leftAllowedPages = false

        // Second navigation gate. Called once per main-frame document, POST
        // included, which shouldOverrideUrlLoading never sees.
        override fun onPageStarted(
            view: WebView?,
            url: String?,
            favicon: Bitmap?,
        ) {
            super.onPageStarted(view, url, favicon)
            enforceMainFrame(view, url)
        }

        // Also checked on every history change, so the gate does not rest on a
        // single callback.
        override fun doUpdateVisitedHistory(
            view: WebView?,
            url: String?,
            isReload: Boolean,
        ) {
            super.doUpdateVisitedHistory(view, url, isReload)
            enforceMainFrame(view, url)
        }

        /**
         * Ends Link when a document outside the allowed pages reaches the main
         * frame. The page is stopped and hidden at once, so it is never shown. Like
         * the back button, it finishes right away: the host gets the payloads Link
         * already delivered, or [LEFT_ALLOWED_PAGES] with the page's host, so an
         * integrator can report a login that needs whitelisting.
         */
        private fun enforceMainFrame(
            view: WebView?,
            url: String?,
        ) {
            if (leftAllowedPages || isAllowedMainFrameUrl(url, disableWhiteList)) return
            leftAllowedPages = true
            view?.stopLoading()
            view?.isVisible = false
            // Only the host, or the scheme for a page without one: the full URL can carry tokens.
            val uri = runCatching { url?.toUri() }.getOrNull()
            val page = uri?.host?.let { "host: $it" } ?: "scheme: ${uri?.scheme}"
            val reason = "$LEFT_ALLOWED_PAGES ($page)"
            Log.w("MeshSDK", "Ended Link: $reason")
            setLinkResult(IllegalStateException(reason))
            super@LinkActivity.finish()
        }

        override fun onPageCommitVisible(
            view: WebView?,
            url: String?,
        ) {
            super.onPageCommitVisible(view, url)
            binding.toolbar.isGone = isLinkUrl(url)
            binding.progress.isVisible = false
        }

        private fun isLinkUrl(url: String?): Boolean {
            return try {
                URL(url).host == linkHost
            } catch (_: Exception) {
                false
            }
        }

        override fun shouldOverrideUrlLoading(
            view: WebView?,
            request: WebResourceRequest?,
        ): Boolean {
            val url = request?.url ?: return true
            val allowInWebView =
                when {
                    disableWhiteList -> isHttpsScheme(url.scheme)
                    else -> isUrlWhitelisted(url)
                }
            if (!allowInWebView && request.isForMainFrame) {
                // Not something we render ourselves (an exchange/OAuth page) -
                // hand it to Android like any wallet deep link, instead of
                // silently dropping it. Custom schemes (wallet://) never match
                // the whitelist either, so this is also how those get opened.
                // Subframe requests (e.g. an embedded iframe) are only ever
                // rejected here, never externalized - launching an app over a
                // blocked iframe would hijack the whole task unexpectedly.
                actionView(url)
            }
            return !allowInWebView // return 'true' to reject loading the url
        }
    }

    inner class ChromeClient : WebChromeClient() {
        private val target
            get() =
                WebView(this@LinkActivity).apply {
                    webViewClient =
                        object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?,
                            ): Boolean {
                                // This popup is never actually rendered - every
                                // navigation attempt is rejected below - so
                                // skipping redirect hops here (as opposed to the
                                // original navigation) doesn't defer to a later
                                // call, it just drops that hop entirely. Wallet
                                // connect popups commonly redirect from a https
                                // bridge to the wallet's custom-scheme deep link,
                                // so the real target is often the redirect.
                                request?.let { actionView(it.url) }
                                return true // return 'true' to reject loading the url
                            }
                        }
                }

        override fun onCreateWindow(
            view: WebView?,
            isDialog: Boolean,
            isUserGesture: Boolean,
            resultMsg: Message?,
        ): Boolean {
            if (resultMsg != null) {
                (resultMsg.obj as WebView.WebViewTransport).webView = target
                resultMsg.sendToTarget()
                return true
            }
            return false
        }

        // getUserMedia({ video }) from Link (KYC live capture). Only the camera,
        // only for the Link origin; the app must also hold CAMERA.
        override fun onPermissionRequest(request: PermissionRequest) {
            val resources = cameraResourcesToGrant(request.origin?.toString(), linkOrigin, request.resources)
            if (resources.isEmpty()) {
                request.deny()
                return
            }
            withCameraPermission { granted -> if (granted) request.grant(resources) else request.deny() }
        }

        // <input type="file">: ID and selfie uploads. With `capture` and an image
        // accept type the camera opens directly, as in a mobile browser; otherwise
        // the system picker. Without this override WebView ignores the tap.
        override fun onShowFileChooser(
            webView: WebView?,
            filePathCallback: ValueCallback<Array<Uri>>?,
            fileChooserParams: FileChooserParams?,
        ): Boolean {
            if (filePathCallback == null || fileChooserParams == null) return false
            deliverFiles(null)
            fileCallback = filePathCallback
            if (fileChooserParams.isCaptureEnabled && acceptsImages(fileChooserParams.acceptTypes)) {
                // Declaring CAMERA in the manifest means the camera app can only be
                // opened once it is granted. If it is refused, fall back to the picker.
                withCameraPermission { granted -> if (granted) takePicture() else openFilePicker(fileChooserParams) }
            } else {
                openFilePicker(fileChooserParams)
            }
            return true
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private val coinbaseLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            result?.data?.data?.let { uri ->
                binding.webView2.apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.cacheMode = WebSettings.LOAD_NO_CACHE
                    loadUrl(uri.toString())
                }
            }
        }

    private fun actionView(uri: Uri) {
        try {
            if (uri.host == CBW_HOST) {
                val intent = packageManager.getLaunchIntentForPackage(CBW_PACKAGE_NAME)
                if (intent != null) {
                    intent.type = Intent.ACTION_VIEW
                    intent.flags = intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK.inv()
                    intent.data = uri
                    coinbaseLauncher.launch(intent)
                } else {
                    startViewIntent(uri)
                }
            } else {
                startViewIntent(uri)
            }
        } catch (_: ActivityNotFoundException) {
            showToast(R.string.not_able_to_perform)
        }
    }

    private fun startViewIntent(uri: Uri) {
        // Without FLAG_ACTIVITY_NEW_TASK, Android ignores the target app's own
        // taskAffinity and pushes its activity onto THIS task's back stack
        // instead of switching to its own task — it renders on top of the host
        // app with no clean way back, rather than as a separate app/task.
        val intent =
            Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        startActivity(intent)
    }
}
