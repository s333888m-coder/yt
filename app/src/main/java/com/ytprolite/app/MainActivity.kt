package com.ytprolite.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.google.android.material.switchmaterial.SwitchMaterial
import com.ytprolite.app.adblock.AdBlockEngine
import com.ytprolite.app.data.AdBlockConfig
import com.ytprolite.app.data.PrefsManager
import com.ytprolite.app.databinding.ActivityMainBinding
import com.ytprolite.app.notify.NotificationHelper
import com.ytprolite.app.service.YouTubeMonitorService
import com.ytprolite.app.web.YTBridgeListener
import com.ytprolite.app.web.YTJsBridge
import java.util.concurrent.atomic.AtomicInteger

class MainActivity : AppCompatActivity(), YTBridgeListener {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: PrefsManager
    private lateinit var adConfig: AdBlockConfig

    private val profileCount = 5
    private val profileWebViews = arrayOfNulls<WebView>(profileCount)
    private val profilePills = mutableListOf<TextView>()
    private val adsBlockedCount = AtomicInteger(0)

    private var customFullscreenView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    private val quickTemplates = listOf(
        "Nice video! 👍",
        "Great explanation 🔥",
        "Thanks for the update!",
        "Bahut badhiya bhai ❤️",
        "Full support! 🙌"
    )

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && prefs.monitorEnabled) {
            YouTubeMonitorService.start(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PrefsManager(this)
        adConfig = prefs.getAdBlockConfig()

        setupProfileBar()
        setupQuickReplyTemplates()
        setupClickListeners()
        setupBackNavigation()

        switchToProfile(prefs.activeProfileIndex)
        handleIncomingIntent(intent)

        requestNotificationPermissionAndStartMonitor()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val url = intent?.getStringExtra("open_url") ?: intent?.dataString
        if (!url.isNullOrBlank() && url.contains("youtu")) {
            getCurrentWebView()?.loadUrl(url)
        }
        if (intent?.getBooleanExtra("open_quick_reply", false) == true) {
            binding.quickReplyDock.visibility = View.VISIBLE
            binding.etQuickReply.requestFocus()
        }
    }

    private fun requestNotificationPermissionAndStartMonitor() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        if (prefs.monitorEnabled) {
            YouTubeMonitorService.start(this)
        }
    }

    private fun setupProfileBar() {
        binding.profileBarContainer.removeAllViews()
        profilePills.clear()

        for (i in 0 until profileCount) {
            val pill = TextView(this).apply {
                text = prefs.getProfileName(i)
                textSize = 12f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                setPadding(26, 10, 26, 10)
                val lp = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = 10
                }
                layoutParams = lp
                setOnClickListener { switchToProfile(i) }
                setOnLongClickListener {
                    showRenameProfileDialog(i)
                    true
                }
            }
            profilePills.add(pill)
            binding.profileBarContainer.addView(pill)
        }
        refreshProfileBarUI()
    }

    private fun refreshProfileBarUI() {
        val active = prefs.activeProfileIndex
        profilePills.forEachIndexed { idx, tv ->
            tv.text = prefs.getProfileName(idx)
            tv.setBackgroundResource(
                if (idx == active) R.drawable.bg_profile_pill_active
                else R.drawable.bg_profile_pill
            )
        }
        binding.tvReplyProfileBadge.text =
            "Instant Reply Profile: ${prefs.getProfileName(active)} (Long-press pill to rename)"
    }

    private fun showRenameProfileDialog(index: Int) {
        val input = EditText(this).apply {
            setText(prefs.getProfileName(index))
            setTextColor(Color.WHITE)
            hint = "Profile Name (e.g. Main / Gaming)"
        }
        AlertDialog.Builder(this)
            .setTitle("Rename Profile ${index + 1}")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                prefs.setProfileName(index, input.text.toString())
                refreshProfileBarUI()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun switchToProfile(index: Int) {
        prefs.activeProfileIndex = index
        refreshProfileBarUI()

        if (profileWebViews[index] == null) {
            val wv = createProfileWebView(index)
            profileWebViews[index] = wv
            binding.webViewContainer.addView(
                wv,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            wv.loadUrl("https://m.youtube.com")
        }

        for (i in 0 until profileCount) {
            profileWebViews[i]?.visibility = if (i == index) View.VISIBLE else View.GONE
        }
    }

    private fun getCurrentWebView(): WebView? = profileWebViews[prefs.activeProfileIndex]

    @SuppressLint("SetJavaScriptEnabled")
    private fun createProfileWebView(profileIndex: Int): WebView {
        val webView = WebView(this)
        val profileKey = "ytpro_profile_$profileIndex"

        runCatching {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                WebViewCompat.setProfile(webView, profileKey)
            }
        }

        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(webView, true)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            useWideViewPort = true
            loadWithOverviewMode = true
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            userAgentString =
                "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.6478.122 Mobile Safari/537.36"
        }

        webView.addJavascriptInterface(YTJsBridge(this), "YTProBridge")

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val url = request?.url?.toString() ?: return null
                if (AdBlockEngine.shouldBlockUrl(url, adConfig)) {
                    onAdBlocked("Method1-Network")
                    return AdBlockEngine.emptyResponse()
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                val profileName = prefs.getProfileName(profileIndex)
                val js = AdBlockEngine.buildInjectionScript(adConfig, profileName)
                view?.evaluateJavascript(js, null)
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (profileIndex != prefs.activeProfileIndex) return
                binding.progressBar.visibility = if (newProgress < 100) View.VISIBLE else View.GONE
                binding.progressBar.progress = newProgress
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (customFullscreenView != null) {
                    callback?.onCustomViewHidden()
                    return
                }
                customFullscreenView = view
                customViewCallback = callback
                binding.fullscreenContainer.addView(view)
                binding.fullscreenContainer.visibility = View.VISIBLE
                binding.topBar.visibility = View.GONE
                binding.bottomBar.visibility = View.GONE
                binding.quickReplyDock.visibility = View.GONE
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }

            override fun onHideCustomView() {
                binding.fullscreenContainer.removeAllViews()
                binding.fullscreenContainer.visibility = View.GONE
                binding.topBar.visibility = View.VISIBLE
                binding.bottomBar.visibility = View.VISIBLE
                customFullscreenView = null
                customViewCallback?.onCustomViewHidden()
                customViewCallback = null
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }

        return webView
    }

    private fun setupQuickReplyTemplates() {
        binding.quickTemplatesContainer.removeAllViews()
        for (tpl in quickTemplates) {
            val chip = TextView(this).apply {
                text = tpl
                textSize = 12f
                setTextColor(Color.WHITE)
                setBackgroundResource(R.drawable.bg_profile_pill)
                setPadding(22, 10, 22, 10)
                val lp = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = 8 }
                layoutParams = lp
                setOnClickListener {
                    binding.etQuickReply.setText(tpl)
                    sendQuickReply(tpl)
                }
            }
            binding.quickTemplatesContainer.addView(chip)
        }
    }

    private fun sendQuickReply(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val wv = getCurrentWebView() ?: return
        val script = AdBlockEngine.buildQuickReplyScript(clean)
        wv.evaluateJavascript(script, null)
        binding.etQuickReply.text.clear()
    }

    private fun setupClickListeners() {
        binding.btnHome.setOnClickListener {
            getCurrentWebView()?.loadUrl("https://m.youtube.com")
        }
        binding.btnSubs.setOnClickListener {
            getCurrentWebView()?.loadUrl("https://m.youtube.com/feed/subscriptions")
        }
        binding.btnQuickReplyToggle.setOnClickListener {
            binding.quickReplyDock.visibility =
                if (binding.quickReplyDock.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        binding.btnSendQuickReply.setOnClickListener {
            sendQuickReply(binding.etQuickReply.text.toString())
        }
        binding.etQuickReply.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendQuickReply(binding.etQuickReply.text.toString())
                true
            } else false
        }
        binding.btnAdBlock.setOnClickListener { showAdBlockSettingsDialog() }
        binding.btnAlerts.setOnClickListener { showAlertsSettingsDialog() }
    }

    private fun showAdBlockSettingsDialog() {
        val view = layoutInflater.inflate(R.layout.dialog_adblock_settings, null)
        val sw1 = view.findViewById<SwitchMaterial>(R.id.swMethod1Network)
        val sw2 = view.findViewById<SwitchMaterial>(R.id.swMethod2Css)
        val sw3 = view.findViewById<SwitchMaterial>(R.id.swMethod3AutoSkip)
        val sw4 = view.findViewById<SwitchMaterial>(R.id.swMethod4JsonPatch)
        val sw5 = view.findViewById<SwitchMaterial>(R.id.swMethod5PopupKiller)
        val swBg = view.findViewById<SwitchMaterial>(R.id.swBackgroundPlay)

        sw1.isChecked = adConfig.method1Network
        sw2.isChecked = adConfig.method2Css
        sw3.isChecked = adConfig.method3AutoSkip
        sw4.isChecked = adConfig.method4JsonPatch
        sw5.isChecked = adConfig.method5PopupKiller
        swBg.isChecked = adConfig.backgroundPlay

        AlertDialog.Builder(this)
            .setView(view)
            .setPositiveButton("Apply & Reload") { _, _ ->
                adConfig = AdBlockConfig(
                    method1Network = sw1.isChecked,
                    method2Css = sw2.isChecked,
                    method3AutoSkip = sw3.isChecked,
                    method4JsonPatch = sw4.isChecked,
                    method5PopupKiller = sw5.isChecked,
                    backgroundPlay = swBg.isChecked
                )
                prefs.saveAdBlockConfig(adConfig)
                getCurrentWebView()?.reload()
                Toast.makeText(this, "AdBlock methods updated!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showAlertsSettingsDialog() {
        val view = layoutInflater.inflate(R.layout.dialog_alerts_settings, null)
        val swMonitor = view.findViewById<SwitchMaterial>(R.id.swMonitorEnabled)
        val swBeep = view.findViewById<SwitchMaterial>(R.id.swBeepSound)
        val swVoice = view.findViewById<SwitchMaterial>(R.id.swVoiceAnnounce)
        val etAdd = view.findViewById<EditText>(R.id.etAddChannel)
        val btnAdd = view.findViewById<Button>(R.id.btnAddTrackedChannel)
        val btnTest = view.findViewById<Button>(R.id.btnTestBeep)
        val tvList = view.findViewById<TextView>(R.id.tvTrackedList)

        swMonitor.isChecked = prefs.monitorEnabled
        swBeep.isChecked = prefs.beepSoundEnabled
        swVoice.isChecked = prefs.voiceAnnounceEnabled

       fun refreshTrackedText() {
            val list = prefs.getTrackedChannels()
            tvList.text = if (list.isEmpty()) {
                "No manual channels added yet.\n(In-app Subscriptions Blue-Dot, Live & Reply scanner is ACTIVE automatically)"
            } else {
                list.joinToString("\n") { "• ${it.name} (${it.channelId})" }
            }
        }
        refreshTrackedText()

        btnAdd.setOnClickListener {
            val parts = etAdd.text.toString().split("|")
            if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                prefs.addTrackedChannel(parts[0], parts[1])
                etAdd.text.clear()
                refreshTrackedText()
                Toast.makeText(this, "Channel added to Live/Video monitor!", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Format use karein: Name|UCxxxxxxxx", Toast.LENGTH_LONG).show()
            }
        }

        btnTest.setOnClickListener {
            val activeName = prefs.getProfileName(prefs.activeProfileIndex)
            NotificationHelper.notifyNewVideo(this, "Demo Channel", "Test Beep Sound Working!", "https://m.youtube.com")
            NotificationHelper.notifyCommentReply(this, "Demo Creator", activeName, "Test reply notification!")
            NotificationHelper.notifyChannelOnlineBlueDot(this, "Demo Channel", activeName)
        }

        AlertDialog.Builder(this)
            .setView(view)
            .setPositiveButton("Save") { _, _ ->
                prefs.monitorEnabled = swMonitor.isChecked
                prefs.beepSoundEnabled = swBeep.isChecked
                prefs.voiceAnnounceEnabled = swVoice.isChecked
                if (prefs.monitorEnabled) {
                    YouTubeMonitorService.start(this)
                } else {
                    YouTubeMonitorService.stop(this)
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (customFullscreenView != null) {
                    getCurrentWebView()?.webChromeClient?.onHideCustomView()
                    return
                }
                val wv = getCurrentWebView()
                if (wv != null && wv.canGoBack()) {
                    wv.goBack()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    override fun onAdBlocked(method: String) {
        val count = adsBlockedCount.incrementAndGet()
        runOnUiThread {
            binding.tvAdBlockedCount.text = "Ads: $count"
        }
    }

    override fun onChannelLive(channelName: String, profileName: String) {
        NotificationHelper.notifyChannelLive(this, channelName, profileName)
    }

    override fun onChannelBlueDot(channelName: String, profileName: String) {
        NotificationHelper.notifyChannelOnlineBlueDot(this, channelName, profileName)
    }

    override fun onCommentReply(channelName: String, profileName: String, preview: String) {
        NotificationHelper.notifyCommentReply(this, channelName, profileName, preview)
    }

    override fun onQuickReplyStatus(success: Boolean, message: String) {
        runOnUiThread {
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        }
    }
}
