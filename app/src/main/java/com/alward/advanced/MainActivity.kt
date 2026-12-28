package com.alward.advanced

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.net.URL
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var editor: WebView
    private val worker = Executors.newSingleThreadExecutor()

    @Suppress("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(11, 36, 80)
        window.navigationBarColor = Color.rgb(8, 29, 65)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        editor = WebView(this)
        editor.settings.javaScriptEnabled = true
        editor.settings.domStorageEnabled = true
        editor.settings.allowFileAccess = true
        editor.settings.allowContentAccess = true
        editor.settings.loadsImagesAutomatically = true
        editor.settings.blockNetworkImage = false
        editor.settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        editor.addJavascriptInterface(ImageClipboardBridge(this), "AndroidBridge")
        editor.webViewClient = WebViewClient()
        editor.webChromeClient = WebChromeClient()
        setContentView(editor)
        editor.loadUrl("file:///android_asset/index.html")
    }

    inner class ImageClipboardBridge(private val context: Context) {
        @JavascriptInterface
        fun copyImage(source: String) {
            worker.execute {
                try {
                    val connection = URL(source).openConnection()
                    connection.connectTimeout = 12000
                    connection.readTimeout = 20000
                    val bitmap = connection.getInputStream().use { BitmapFactory.decodeStream(it) }
                        ?: throw IllegalStateException("Invalid image")
                    val dir = File(cacheDir, "shared_images").apply { mkdirs() }
                    val file = File(dir, "alward_image_" + System.currentTimeMillis() + ".png")
                    file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                    bitmap.recycle()
                    val uri: Uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
                    val clip = ClipData.newUri(contentResolver, "صورة من الورود المجاني", uri)
                    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(clip)
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(context, "تم نسخ الصورة إلى الحافظة؛ يمكنك لصقها في تطبيق آخر", Toast.LENGTH_LONG).show()
                    }
                } catch (ex: Exception) {
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(context, "تعذر نسخ الصورة. تأكد من اتصال الإنترنت وأن الصورة متاحة.", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        worker.shutdown()
        editor.destroy()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Android API")
    override fun onBackPressed() {
        if (editor.canGoBack()) editor.goBack() else super.onBackPressed()
    }
}
