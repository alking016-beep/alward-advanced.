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
    private lateinit var rootLayout: android.widget.FrameLayout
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
        rootLayout = android.widget.FrameLayout(this)
        rootLayout.addView(editor, android.widget.FrameLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(rootLayout)
        editor.loadUrl("file:///android_asset/index.html")
    }

    inner class ImageClipboardBridge(private val context: Context) {
        @JavascriptInterface
        fun importSharedConversation(sharedUrl: String) {
            Handler(Looper.getMainLooper()).post { startSharedConversationImport(sharedUrl) }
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
                    Handler(Looper.getMainLooper()).post { Toast.makeText(context, "تم نسخ الصورة إلى الحافظة؛ يمكنك لصقها في تطبيق آخر", Toast.LENGTH_LONG).show() }
                } catch (ex: Exception) {
                    Handler(Looper.getMainLooper()).post { Toast.makeText(context, "تعذر نسخ الصورة. تأكد من اتصال الإنترنت وأن الصورة متاحة.", Toast.LENGTH_LONG).show() }
                }
            }
        }
    }

    @Suppress("SetJavaScriptEnabled")
    private fun startSharedConversationImport(sharedUrl: String) {
        val uri = try { URI(sharedUrl) } catch (_: Exception) { null }
        val host = uri?.host?.lowercase()
        val path = uri?.path.orEmpty()
        if (uri?.scheme != "https" || (host != "chatgpt.com" && host != "chat.openai.com") || !(path.startsWith("/share/") || path.startsWith("/s/"))) {
            editor.evaluateJavascript("window.onSharedConversationImported && window.onSharedConversationImported(" + JSONObject.quote(JSONObject().put("ok", false).put("error", "الرابط غير صحيح. استخدم رابط مشاركة عام من ChatGPT.").toString()) + ")", null)
            return
        }
        Toast.makeText(this, "جارٍ فتح المشاركة وقراءة المحادثة...", Toast.LENGTH_SHORT).show()
        val container = android.widget.FrameLayout(this)
        val loader = WebView(this)
        loader.settings.javaScriptEnabled = true
        loader.settings.domStorageEnabled = true
        loader.settings.loadsImagesAutomatically = true
        loader.settings.blockNetworkImage = false
        loader.settings.allowContentAccess = true
        loader.settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        loader.webChromeClient = WebChromeClient()
        container.addView(loader, android.widget.FrameLayout.LayoutParams(1, 1))
        val root = rootLayout
        root.addView(container, android.view.ViewGroup.LayoutParams(2, 2))
        var finished = false
        fun finishImport(payload: String) {
            if (finished) return
            finished = true
            try { loader.stopLoading(); loader.destroy() } catch (_: Exception) {}
            try { root?.removeView(container) } catch (_: Exception) {}
            editor.evaluateJavascript("window.onSharedConversationImported && window.onSharedConversationImported(" + JSONObject.quote(payload) + ")", null)
        }
        val timeout = Handler(Looper.getMainLooper())
        timeout.postDelayed({
            finishImport(JSONObject().put("ok", false).put("error", "انتهت مهلة تحميل صفحة المشاركة. تحقق من اتصال الإنترنت، ثم حاول مرة أخرى.").toString())
        }, 45000)
        loader.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                if (finished) return
                val js = "(function(){var body=document.body;var turns=document.querySelectorAll('[data-message-author-role],article,[data-testid*=conversation-turn]');var text=(body&&(body.innerText||body.textContent)||'').trim();var html=(document.querySelector('main')||body).innerHTML;return JSON.stringify({title:document.title||'محادثة ChatGPT',html:html,text:text,turns:turns.length});})()"
                var attempts = 0
                fun poll() {
                    if (finished) return
                    view.evaluateJavascript(js) { raw ->
                        if (finished) return@evaluateJavascript
                        try {
                            val decoded = org.json.JSONTokener(raw ?: "null").nextValue() as? String
                            val page = if (decoded != null) JSONObject(decoded) else JSONObject()
                            val html = page.optString("html")
                            val text = page.optString("text").trim()
                            attempts++
                            if (text.length < 100 && attempts < 25) {
                                Handler(Looper.getMainLooper()).postDelayed({ poll() }, 1000)
                                return@evaluateJavascript
                            }
                            if (text.length < 40 && !html.contains("<img", true)) {
                                finishImport(JSONObject().put("ok", false).put("error", "وصلنا إلى صفحة المشاركة، لكن لم تظهر الرسائل داخلها. افتح الرابط في متصفح الهاتف وتأكد أن المحادثة تظهر كاملة دون تسجيل دخول، ثم أعد المحاولة.").toString())
                                return@evaluateJavascript
                            }
                            worker.execute {
                                val result = try {
                                    val doc = Jsoup.parseBodyFragment(html, sharedUrl)
                                    val content = doc.body()
                                    content.select("script,style,link,meta,nav,header,footer,button,input,textarea,form,iframe,svg,canvas,noscript").remove()
                                    content.select("[hidden],[aria-hidden=true]").remove()
                                    content.select("*").forEach { el ->
                                        val attrs = el.attributes().asList().map { it.key }
                                        attrs.forEach { key ->
                                            val k = key.lowercase()
                                            if (k.startsWith("on") || k == "class" || k == "id" || k == "srcset" || k == "srcdoc") el.removeAttr(key)
                                        }
                                        if (el.tagName() == "img") {
                                            val src = el.absUrl("src").ifBlank { el.absUrl("data-src") }.ifBlank { el.absUrl("data-original") }
                                            if (src.startsWith("https://")) { el.attr("src", src); el.attr("alt", el.attr("alt").ifBlank { "صورة من محادثة ChatGPT" }); el.attr("style", "max-width:100%;height:auto;display:block;margin:12px auto") } else el.remove()
                                        }
                                    }
                                    val title = page.optString("title").ifBlank { "محادثة ChatGPT" }.take(180)
                                    val safeTitle = title.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                                    JSONObject().put("ok", true).put("title", title).put("html", "<h1>$safeTitle</h1>" + content.html()).toString()
                                } catch (ex: Exception) { JSONObject().put("ok", false).put("error", ex.message ?: "تعذر تجهيز محتوى المحادثة").toString() }
                                runOnUiThread { timeout.removeCallbacksAndMessages(null); finishImport(result) }
                            }
                        } catch (ex: Exception) {
                            finishImport(JSONObject().put("ok", false).put("error", "تعذر قراءة محتوى صفحة المشاركة بعد تحميلها.").toString())
                        }
                    }
                }
                Handler(Looper.getMainLooper()).postDelayed({ poll() }, 1800)
            }
        }
                loader.loadUrl(sharedUrl)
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
