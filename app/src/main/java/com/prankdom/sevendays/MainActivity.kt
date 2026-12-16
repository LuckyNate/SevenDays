package com.prankdom.sevendays

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader

class MainActivity : android.app.Activity() {
    private val alerts by lazy { CountdownAlerts(this) }
    private val timerAlerts by lazy { CustomTimerAlerts(this) }
    private val updater by lazy { AppUpdater(this) }
    private val selfTextTest by lazy { SelfTextTest(this) }
    private var gameView: WebView? = null
    private var pendingNotificationTarget = TARGET_COUNTDOWN

    companion object {
        private const val NOTIFICATION_REQUEST = 4710
        private const val TARGET_COUNTDOWN = 1
        private const val TARGET_TIMER = 2
    }

    inner class AppBridge {
        @JavascriptInterface
        fun syncCountdownAlerts(deadline: String) {
            val timestamp = deadline.toLongOrNull() ?: return
            runOnUiThread { alerts.sync(timestamp) }
        }

        @JavascriptInterface
        fun countdownAlertsEnabled(): Boolean = alerts.enabled()

        @JavascriptInterface
        fun enableCountdownAlerts() {
            runOnUiThread { requestCountdownAlerts() }
        }

        @JavascriptInterface
        fun syncCustomTimer(phase: String, deadline: String, rare: String) {
            if (phase !in setOf("running", "paused", "finished", "idle")) return
            val timestamp = deadline.toLongOrNull() ?: 0L
            val outcome = when (rare) {
                "true" -> true
                "false" -> false
                else -> null
            }
            runOnUiThread { timerAlerts.sync(phase, timestamp, outcome) }
        }

        @JavascriptInterface
        fun completeCustomTimer(deadline: String, rare: Boolean): Boolean {
            return timerAlerts.complete(deadline.toLongOrNull() ?: 0L, rare)
        }

        @JavascriptInterface
        fun requestTimerNotifications() {
            runOnUiThread { requestTimerAlerts() }
        }

        @JavascriptInterface
        fun selfTextAvailable(): Boolean = SelfTextTest.available

        @JavascriptInterface
        fun openSelfTextTest() {
            if (SelfTextTest.available) runOnUiThread { selfTextTest.open() }
        }

        @JavascriptInterface
        fun giftOrigin(): String = BuildConfig.GIFT_ORIGIN

        @JavascriptInterface
        fun openGiftCheckout(token: String, deadline: String) {
            val origin = BuildConfig.GIFT_ORIGIN
            if (origin.isEmpty() || !Regex("[a-f0-9]{64}").matches(token) ||
                deadline.toLongOrNull() == null) return
            runOnUiThread {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("$origin/checkout#$token:$deadline")))
                } catch (_: android.content.ActivityNotFoundException) {
                    gameView?.evaluateJavascript("window.SevenDaysGift?.browserUnavailable()", null)
                }
            }
        }

        @JavascriptInterface
        fun setOrientation(mode: String) {
            runOnUiThread { applyOrientationMode(mode) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        applyOrientationMode(intent.getStringExtra("orientationMode") ?: "both")

        val assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        val webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.loadsImagesAutomatically = true
            addJavascriptInterface(AppBridge(), "SevenDaysApp")

            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?) =
                    request?.url?.let(assetLoader::shouldInterceptRequest)
            }
        }

        gameView = webView
        setContentView(webView)
        webView.loadUrl("https://appassets.androidplatform.net/assets/index.html")
    }

    override fun onResume() {
        super.onResume()
        updater.resume()
        alerts.restore()
        timerAlerts.restore()
        refreshAlertButton()
        gameView?.evaluateJavascript("window.SevenDaysGift?.refresh()", null)
    }

    override fun onPause() {
        updater.pause()
        super.onPause()
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (!selfTextTest.handleResult(requestCode, resultCode, data)) {
            super.onActivityResult(requestCode, resultCode, data)
        }
    }

    private fun requestCountdownAlerts() = requestNotifications(TARGET_COUNTDOWN)

    private fun requestTimerAlerts() = requestNotifications(TARGET_TIMER)

    @Suppress("DEPRECATION")
    private fun requestNotifications(target: Int) {
        val enabled = if (target == TARGET_TIMER) timerAlerts.enabled() else alerts.enabled()
        if (enabled) {
            refreshAlertButton()
            return
        }
        pendingNotificationTarget = target
        val permission = Manifest.permission.POST_NOTIFICATIONS
        val prefs = getSharedPreferences("notification_prompt", MODE_PRIVATE)
        val granted = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
        if (granted || (prefs.getBoolean("asked", false) &&
            !shouldShowRequestPermissionRationale(permission))) {
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        } else {
            requestPermissions(arrayOf(permission), NOTIFICATION_REQUEST)
        }
    }

    @Suppress("DEPRECATION")
    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != NOTIFICATION_REQUEST) return
        if (grantResults.isNotEmpty()) {
            getSharedPreferences("notification_prompt", MODE_PRIVATE).edit().putBoolean("asked", true).apply()
        }
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            if (pendingNotificationTarget == TARGET_TIMER) timerAlerts.permissionGranted()
            else alerts.permissionGranted()
        }
        pendingNotificationTarget = TARGET_COUNTDOWN
        refreshAlertButton()
    }

    private fun refreshAlertButton() {
        gameView?.evaluateJavascript(
            "window.dispatchEvent(new Event('sevendays-notification-permission'))", null
        )
    }

    private fun applyOrientationMode(mode: String) {
        requestedOrientation = when (mode.lowercase()) {
            "portrait" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            "landscape" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
        }
    }
}
