package com.alward.advanced

import android.app.Activity
import android.os.Bundle
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient

class MainActivity : Activity() {
    private lateinit var editor: WebView

    @Suppress("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        editor = WebView(this)
        editor.settings.javaScriptEnabled = true
        editor.settings.domStorageEnabled = true
        editor.settings.allowFileAccess = true
        editor.settings.allowContentAccess = true
        editor.settings.loadsImagesAutomatically = true
        editor.settings.blockNetworkImage = false
        editor.settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        editor.webViewClient = WebViewClient()
        editor.webChromeClient = WebChromeClient()
        setContentView(editor)
        editor.loadUrl("file:///android_asset/index.html")
    }

    @Deprecated("Deprecated in Android API")
    override fun onBackPressed() {
        if (editor.canGoBack()) editor.goBack() else super.onBackPressed()
    }
}
