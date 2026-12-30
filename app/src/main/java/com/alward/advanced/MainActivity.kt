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
import java.net.URI
import org.json.JSONObject
import org.jsoup.Jsoup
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
        fun importSharedConversation(sharedUrl: String) {
            worker.execute {
                val response = try {
                    val uri = URI(sharedUrl)
                    val host = uri.host?.lowercase()
                    if (uri.scheme != "https" || (host != "chatgpt.com" && host != "chat.openai.com") || !(uri.path.orEmpty().startsWith("/share/") || uri.path.orEmpty().startsWith("/s/"))) throw IllegalArgumentException("الرابط غير صحيح. استخدم رابط مشاركة عام من ChatGPT.")
                    val doc = Jsoup.connect(sharedUrl).userAgent("Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36").timeout(25000).maxBodySize(8 * 1024 * 1024).followRedirects(true).get()
                    val content = (doc.select("main").first() ?: doc.select("article").first() ?: doc.body()).clone()
                    content.select("script,style,link,meta,nav,header,footer,button,input,textarea,form,iframe,svg,canvas,noscript").remove()
                    content.select("[hidden],[aria-hidden=true]").remove()
                    content.select("*").forEach { el ->
                        val attrs = el.attributes().asList().map { it.key }
                        attrs.forEach { key ->
                            val k = key.lowercase()
                            if (k.startsWith("on") || k == "class" || k == "id" || k == "style" || k == "srcset" || k == "srcdoc") el.removeAttr(key)
                        }
                        if (el.tagName() == "img") {
                            val src = el.absUrl("src").ifBlank { el.absUrl("data-src") }
                            if (src.startsWith("https://")) { el.attr("src", src); el.attr("alt", el.attr("alt").ifBlank { "صورة من محادثة ChatGPT" }); el.attr("style", "max-width:100%;height:auto;display:block;margin:12px auto") } else el.remove()
                        }
                        if (el.tagName() == "a") { val href = el.absUrl("href"); if (href.startsWith("https://")) el.attr("href", href) else el.unwrap() }
                    }
                    val title = doc.title().ifBlank { "محادثة ChatGPT" }.take(180)
                    val bodyHtml = content.html()
                    val visibleText = content.text().trim()
                    if (visibleText.length < 20 && content.select("img").isEmpty()) throw IllegalStateException("تعذر استخراج محتوى المحادثة. قد تتطلب صفحة المشاركة تحميل JavaScript أو قد لا تكون متاحة للعامة.")
                    val safeTitle = title.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                    JSONObject().put("ok", true).put("title", title).put("html", "<h1>$safeTitle</h1>$bodyHtml").toString()
                } catch (ex: Exception) { JSONObject().put("ok", false).put("error", ex.message ?: "تعذر استيراد رابط المحادثة").toString() }
                val quoted = JSONObject.quote(response)
                Handler(Looper.getMainLooper()).post { editor.evaluateJavascript("window.onSharedConversationImported && window.onSharedConversationImported($quoted)", null) }
            }
        }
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
