package com.meshconnect.link.ui

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Message
import android.util.Log
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_NO
import androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.google.gson.Gson
import com.meshconnect.link.BuildConfig
import com.meshconnect.link.R
import com.meshconnect.link.databinding.LinkActivityBinding
import com.meshconnect.link.entity.LinkConfiguration
import com.meshconnect.link.entity.LinkEvent
import com.meshconnect.link.entity.LinkPayload
import com.meshconnect.link.utils.LinkUrlOptions
import com.meshconnect.link.utils.alertDialog
import com.meshconnect.link.utils.buildLinkURL
import com.meshconnect.link.utils.decodeToken
import com.meshconnect.link.utils.getOnLoadedScript
import com.meshconnect.link.utils.getParcelable
import com.meshconnect.link.utils.getThemeName
import com.meshconnect.link.utils.intent
import com.meshconnect.link.utils.isSystemThemeDark
import com.meshconnect.link.utils.isUrlWhitelisted
import com.meshconnect.link.utils.observeEvent
import com.meshconnect.link.utils.openTrueAuth
import com.meshconnect.link.utils.origin
import com.meshconnect.link.utils.showToast
import com.meshconnect.link.utils.systemBarColor
import com.meshconnect.link.utils.viewBinding
import com.meshconnect.link.utils.viewModel
import com.meshconnect.link.utils.windowInsetsController
import java.net.URL

internal class LinkActivity : AppCompatActivity() {
    companion object {
        private const val TOKEN = "token"
        private const val ACCESS_TOKENS = "access_tokens"
        private const val DISABLE_WHITELIST = "disable_whitelist"
        private const val DATA = "data"
        private const val LANGUAGE = "language"
        private const val FIAT_CURRENCY = "fiat_currency"
        private const val THEME = "theme"
        private const val MAX_TOAST_MSG_LENGTH = 38
        private const val CBW_HOST = "wallet.coinbase.com"
        private const val CBW_PACKAGE_NAME = "org.toshi"

        fun getLinkIntent(
            activity: Context,
            config: LinkConfiguration,
        ): Intent {
            val intent =
                intent<LinkActivity>(activity)
                    .putExtra(TOKEN, config.token)
                    .putExtra(DISABLE_WHITELIST, config.disableDomainWhiteList)
                    .putExtra(LANGUAGE, config.language)
                    .putExtra(FIAT_CURRENCY, config.displayFiatCurrency)
                    .putExtra(THEME, getThemeName(config.theme))

            val accessTokens = config.accessTokens

            if (!accessTokens.isNullOrEmpty()) {
                intent.putExtra(ACCESS_TOKENS, Gson().toJson(accessTokens))
            }
            return intent
        }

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

    override fun onCreate(savedInstanceState: Bundle?) {
        val link =
            runCatching {
                val options =
                    LinkUrlOptions(
                        theme = intent.getStringExtra(THEME),
                        language = intent.getStringExtra(LANGUAGE),
                        fiatCurrency = intent.getStringExtra(FIAT_CURRENCY),
                    )
                buildLinkURL(decodeToken(intent.getStringExtra(TOKEN)), options, isSystemThemeDark())
            }
        // Set before super.onCreate, so the activity starts in Link's theme with no recreate: the
        // dialogs and the WebView's prefers-color-scheme then match the bars.
        link.onSuccess { (_, isDarkTheme) ->
            delegate.localNightMode = if (isDarkTheme) MODE_NIGHT_YES else MODE_NIGHT_NO
        }
        super.onCreate(savedInstanceState)

        link.onSuccess { (url, isDarkTheme) ->
            setContentView(binding.root)

            applyTheme(isDarkTheme)

            binding.back.setOnClickListener { onBack() }
            binding.close.setOnClickListener { showCloseDialog() }
            binding.toolbar.isVisible = false

            observeLinkEvent()
            observeThrowable()
            openWebView(url)

            WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        }.onFailure { throwable ->
            Log.e("MeshSDK", "Failed to initialize SDK", throwable)
            setExitResult(throwable)
            super.finish()
        }
    }

    // Called once, before Link loads. Like the page, the bars don't follow a device switch
    // while Link is open. Link runs in its own activity, so the host's bars come back on close.
    private fun applyTheme(isDarkTheme: Boolean) {
        val color = systemBarColor(isDarkTheme)
        findViewById<ViewGroup>(android.R.id.content).setBackgroundColor(color)

        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.statusBarColor = color
        window.navigationBarColor = color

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
                    /** To re-enable the TrueAuth replace with [onTrueAuthEvent] **/
                    showToast(R.string.integration_disabled)
                }
            }
        }
    }

    @Suppress("UnusedPrivateMember")
    private fun onTrueAuthEvent(event: LinkEvent.TrueAuth) {
        openTrueAuth(
            lifecycleScope = lifecycleScope,
            webView = binding.webView,
            webViewContainer = binding.webViewContainer,
            event = event,
            onError = { showToast(R.string.not_able_to_perform) },
        )
    }

    private fun onLinkLoaded() {
        val script =
            getOnLoadedScript(
                version = BuildConfig.VERSION,
                accessTokens = intent.getStringExtra(ACCESS_TOKENS),
            )
        binding.webView.evaluateJavascript(script, null)
    }

    override fun finish() {
        val payloads = viewModel.payloads
        if (payloads.isNotEmpty()) {
            setSuccessResult(payloads)
        } else {
            setExitResult(viewModel.error)
        }
        super.finish()
    }

    private fun setSuccessResult(payloads: List<LinkPayload>) {
        setResult(RESULT_OK, LinkSuccess(payloads))
    }

    private fun setExitResult(throwable: Throwable?) {
        setResult(RESULT_CANCELED, LinkExit(throwable?.message))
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
        val disableWhiteList = intent.getBooleanExtra(DISABLE_WHITELIST, false)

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
            // Old WebViews: the bridge cannot tell who sent a message.
            webView.addJavascriptInterface(JSBridge(viewModel::onJsonReceived), JSBridge.NAME)
        }
    }

    inner class WebClient(
        private val disableWhiteList: Boolean,
        private val linkHost: String,
    ) : WebViewClient() {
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
            } catch (expected: Exception) {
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
                    disableWhiteList -> url.scheme.equals("https", ignoreCase = true)
                    else -> isUrlWhitelisted(url.toString(), url.host.orEmpty())
                }
            if (!allowInWebView && request?.isForMainFrame == true) {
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
                                // connect popups commonly redirect from an https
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
        } catch (expected: ActivityNotFoundException) {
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
