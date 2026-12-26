package com.freelist.data.plugin

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * 插件 JS 的宿主 WebView：在后台线程同步等待主线程完成加载 / 求值。
 * 只用于少数必须执行页面脚本才能拿到音频地址的站点，以及 Cloudflare 验证。
 */
internal class WebViewRenderer(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    var defaultUserAgent: String? = null
        private set

    fun userAgent(): String {
        defaultUserAgent?.let { return it }
        val ua = runCatching { WebSettings.getDefaultUserAgent(context) }.getOrNull()
            ?: MOBILE_UA
        defaultUserAgent = ua
        return ua
    }

    fun open(url: String, desktop: Boolean, nativeUA: Boolean, sniff: Boolean): RenderSession {
        val sessionRef = AtomicReference<RenderSession?>()
        val errorRef = AtomicReference<Throwable?>()
        runOnMainSync {
            try {
                @SuppressLint("SetJavaScriptEnabled")
                val web = WebView(context)
                web.setBackgroundColor(0)
                web.visibility = View.INVISIBLE
                val settings = web.settings
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.databaseEnabled = true
                settings.loadWithOverviewMode = true
                settings.useWideViewPort = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                settings.javaScriptCanOpenWindowsAutomatically = true
                settings.userAgentString = if (nativeUA) userAgent() else if (desktop) DESKTOP_UA else MOBILE_UA
                val requests = CopyOnWriteArrayList<String>()
                val loaded = CountDownLatch(1)
                web.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, pageUrl: String?) {
                        loaded.countDown()
                    }

                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): WebResourceResponse? {
                        if (sniff) {
                            val reqUrl = request?.url?.toString().orEmpty()
                            if (reqUrl.startsWith("http") && !isStaticAsset(reqUrl) && requests.size < 120) {
                                if (!requests.contains(reqUrl)) requests.add(reqUrl)
                            }
                        }
                        return null
                    }
                }
                web.loadUrl(url)
                sessionRef.set(RenderSession(web, loaded, requests, mainHandler))
            } catch (t: Throwable) {
                errorRef.set(t)
            }
        }
        errorRef.get()?.let { throw IllegalStateException("无法启动页面渲染：${it.message}", it) }
        return sessionRef.get() ?: throw IllegalStateException("无法启动页面渲染")
    }

    fun cookieHeader(url: String): String {
        var value = ""
        runCatching {
            runOnMainSync {
                value = CookieManager.getInstance().getCookie(url).orEmpty()
            }
        }
        return value
    }

    fun setCookie(url: String, cookie: String) {
        runCatching {
            runOnMainSync {
                val cm = CookieManager.getInstance()
                cm.setAcceptCookie(true)
                cm.setCookie(url, cookie)
                cm.flush()
            }
        }
    }

    /** 主线程同步执行：调用方都在 IO 线程，主线程偶尔被占用不会死锁 */
    fun runOnMainSync(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
            return
        }
        val latch = CountDownLatch(1)
        mainHandler.post {
            try {
                block()
            } finally {
                latch.countDown()
            }
        }
        if (!latch.await(20, TimeUnit.SECONDS)) throw IllegalStateException("WebView 主线程等待超时")
    }

    private fun isStaticAsset(url: String): Boolean {
        val path = url.substringBefore('?').lowercase()
        return STATIC_SUFFIXES.any { path.endsWith(it) }
    }

    internal class RenderSession(
        private val webView: WebView,
        private val loaded: CountDownLatch,
        val requests: CopyOnWriteArrayList<String>,
        private val mainHandler: Handler
    ) {
        private var closed = false

        fun awaitLoad(timeoutMs: Long): Boolean {
            return runCatching { loaded.await(timeoutMs.coerceAtLeast(1000L), TimeUnit.MILLISECONDS) }
                .getOrDefault(false)
        }

        fun evaluate(script: String, timeoutMs: Long = 8000L): String {
            if (closed) return ""
            val resultRef = AtomicReference<String?>(null)
            val latch = CountDownLatch(1)
            val run = Runnable {
                try {
                    webView.evaluateJavascript(script) { value ->
                        resultRef.set(value)
                        latch.countDown()
                    }
                } catch (_: Throwable) {
                    latch.countDown()
                }
            }
            if (Looper.myLooper() == Looper.getMainLooper()) run.run() else mainHandler.post(run)
            if (!latch.await(timeoutMs, TimeUnit.MILLISECONDS)) return ""
            val raw = resultRef.get() ?: return ""
            if (raw == "null" || raw == "undefined") return ""
            return runCatching {
                val parsed = org.json.JSONTokener(raw).nextValue()
                when (parsed) {
                    null, org.json.JSONObject.NULL -> ""
                    is String -> parsed
                    else -> parsed.toString()
                }
            }.getOrElse { raw.trim('"') }
        }

        fun close() {
            if (closed) return
            closed = true
            val run = Runnable {
                runCatching { webView.stopLoading() }
                runCatching { webView.webViewClient = WebViewClient() }
                runCatching { webView.removeAllViews() }
                runCatching { webView.destroy() }
            }
            if (Looper.myLooper() == Looper.getMainLooper()) run.run() else mainHandler.post(run)
        }
    }

    companion object {
        const val MOBILE_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
        const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
        private val STATIC_SUFFIXES = listOf(
            ".js", ".css", ".png", ".jpg", ".jpeg", ".gif", ".webp", ".svg", ".ico",
            ".woff", ".woff2", ".ttf", ".otf", ".map"
        )
    }
}
