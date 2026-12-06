package com.prankdom.sevendays

import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader

class MainActivity : android.app.Activity() {
    private val updater by lazy { AppUpdater(this) }
    private val selfTextTest by lazy { SelfTextTest(this) }
    private var gameView: WebView? = null

    inner class AppBridge {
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

    private fun applyOrientationMode(mode: String) {
        requestedOrientation = when (mode.lowercase()) {
            "portrait" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            "landscape" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
        }
    }
}
