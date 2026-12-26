package com.freelist.data.plugin

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import com.freelist.common.AppFeedback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import org.mozilla.javascript.BaseFunction
import org.mozilla.javascript.Context as JsContext
import org.mozilla.javascript.Function
import org.mozilla.javascript.JavaScriptException
import org.mozilla.javascript.Scriptable
import org.mozilla.javascript.ScriptableObject
import org.mozilla.javascript.Undefined
import java.io.File
import java.net.URLEncoder
import java.nio.charset.Charset
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import kotlin.math.min

internal class JsHostError(message: String, val status: Int? = null) : RuntimeException(message)

/**
 * ShunSources JS 插件宿主 API。所有方法都以普通 JS 函数对象的形式挂到每个源的 `host` 上，
 * 这样脚本里的 try/catch 能拿到带 status 的 JS Error，而不是不透明的 Java 异常。
 */
internal class PluginHost(
    private val context: Context,
    private val client: OkHttpClient,
    private val prefs: SharedPreferences,
    private val renderer: WebViewRenderer,
    private val cacheDir: File,
    private val sourceId: String,
    private val logSink: (String) -> Unit
) {
    fun build(cx: JsContext, scope: Scriptable): Scriptable {
        val host = cx.newObject(scope)
        putFunction(host, "getString") { cx, scope, args ->
            requestText(cx, scope, args)
        }
        putFunction(host, "getJson") { cx, scope, args ->
            val result = performRequest(args)
            if (result.code !in 200..299) throw JsHostError("HTTP ${result.code}", result.code)
            jsonToJs(cx, scope, parseJsonLoose(result.body))
        }
        putFunction(host, "getHtml") { cx, scope, args ->
            val result = performRequest(args)
            if (result.code !in 200..299) throw JsHostError("HTTP ${result.code}", result.code)
            val base = result.finalUrl.ifBlank { argStr(args, 0) }
            val doc = Jsoup.parse(result.body, base)
            wrapElement(cx, scope, doc, doc)
        }
        putFunction(host, "parseHtml") { cx, scope, args ->
            val html = argStr(args, 0)
            val base = argStr(args, 1).ifBlank { "https://localhost/" }
            val doc = Jsoup.parse(html, base)
            wrapElement(cx, scope, doc, doc)
        }
        putFunction(host, "getStrings") { cx, scope, args ->
            requestStrings(cx, scope, args)
        }
        putFunction(host, "fetch") { cx, scope, args ->
            val result = performRequest(args)
            val obj = cx.newObject(scope)
            ScriptableObject.putProperty(obj, "status", result.code.toDouble())
            ScriptableObject.putProperty(obj, "body", result.body)
            ScriptableObject.putProperty(obj, "url", result.finalUrl)
            ScriptableObject.putProperty(obj, "ok", result.code in 200..299)
            obj
        }
        putFunction(host, "status") { cx, scope, args ->
            val url = argStr(args, 0)
            val options = parseOptions(argMap(args, 1), url)
            val request = buildRequest(url, options, range = "bytes=0-1")
            val result = runCatching {
                client.newBuilder().callTimeout(options.timeoutMs, TimeUnit.MILLISECONDS).build()
                    .newCall(request).execute().use { it.code.toDouble() }
            }.getOrElse { throw JsHostError(it.message ?: "网络请求失败") }
            result
        }
        putFunction(host, "finalUrl") { cx, scope, args ->
            val url = argStr(args, 0)
            val options = parseOptions(argMap(args, 1), url)
            val request = buildRequest(url, options, range = "bytes=0-0")
            runCatching {
                client.newBuilder().callTimeout(options.timeoutMs, TimeUnit.MILLISECONDS).build()
                    .newCall(request).execute().use { it.request.url.toString() }
            }.getOrElse { throw JsHostError(it.message ?: "网络请求失败") }
        }
        putFunction(host, "render") { cx, scope, args ->
            renderPage(cx, scope, args)
        }
        putFunction(host, "sniff") { cx, scope, args ->
            sniffAudio(cx, scope, args)
        }
        putFunction(host, "cookies") { _, _, args ->
            renderer.cookieHeader(argStr(args, 0))
        }
        putFunction(host, "getPref") { _, _, args ->
            val key = prefKey(argStr(args, 0))
            if (prefs.contains(key)) prefs.getString(key, "").orEmpty()
            else args.getOrNull(1)?.takeUnless { it === Undefined.instance } ?: null
        }
        putFunction(host, "setPref") { _, _, args ->
            val key = prefKey(argStr(args, 0))
            val value = args.getOrNull(1)
            val editor = prefs.edit()
            if (value == null || value === Undefined.instance) editor.remove(key) else editor.putString(key, JsContext.toString(value))
            editor.apply()
            true
        }
        putFunction(host, "readCache") { _, _, args ->
            val file = cacheFile(argStr(args, 0))
            if (file != null && file.isFile) runCatching { file.readText() }.getOrNull() else null
        }
        putFunction(host, "writeCache") { _, _, args ->
            val file = cacheFile(argStr(args, 0)) ?: return@putFunction false
            val value = args.getOrNull(1)
            runCatching {
                file.parentFile?.mkdirs()
                if (value == null || value === Undefined.instance) file.delete() else file.writeText(JsContext.toString(value))
                true
            }.getOrDefault(false)
        }
        putFunction(host, "cacheAge") { _, _, args ->
            val file = cacheFile(argStr(args, 0))
            if (file != null && file.isFile) (System.currentTimeMillis() - file.lastModified()).toDouble() else -1.0
        }
        putFunction(host, "sleep") { _, _, args ->
            val ms = argNumber(args, 0, 0.0).toLong().coerceIn(0L, 10_000L)
            runCatching { Thread.sleep(ms) }
            ""
        }
        putFunction(host, "log") { _, _, args ->
            val message = argStr(args, 0)
            logSink(message)
            message
        }
        putFunction(host, "progress") { _, _, args ->
            val value = args.getOrNull(0)
            if (value != null && value !== Undefined.instance) logSink("progress: ${JsContext.toString(value)}")
            null
        }
        putFunction(host, "toast") { _, _, args ->
            AppFeedback.show(argStr(args, 0))
            true
        }
        putFunction(host, "userAgent") { _, _, args ->
            if (argBoolean(args, 0, false)) WebViewRenderer.DESKTOP_UA else WebViewRenderer.MOBILE_UA
        }
        putFunction(host, "webViewUA") { _, _, _ -> renderer.userAgent() }
        putFunction(host, "md5") { _, _, args -> digestHex("MD5", argStr(args, 0)) }
        putFunction(host, "sha256") { _, _, args -> digestHex("SHA-256", argStr(args, 0)) }
        putFunction(host, "uuid") { _, _, _ -> UUID.randomUUID().toString().replace("-", "") }
        putFunction(host, "base64Decode") { _, _, args ->
            val raw = argStr(args, 0)
            val bytes = runCatching { Base64.decode(raw, Base64.DEFAULT) }
                .recoverCatching { Base64.decode(raw, Base64.URL_SAFE) }
                .getOrNull()
            if (bytes == null) "" else runCatching { String(bytes, Charsets.UTF_8) }.getOrDefault("")
        }
        putFunction(host, "base64Encode") { _, _, args ->
            Base64.encodeToString(argStr(args, 0).toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        }
        putFunction(host, "htmlDecode") { _, _, args ->
            Parser.unescapeEntities(argStr(args, 0), false)
        }
        putFunction(host, "aesEcbDecrypt") { _, _, args ->
            aesEcbDecrypt(argStr(args, 0), argStr(args, 1))
        }
        ScriptableObject.putProperty(host, "playsAnyDownload", true)
        return host
    }

    // ---------------------------------------------------------------- HTTP

    private data class HostOptions(
        val desktop: Boolean,
        val nativeUA: Boolean,
        val method: String,
        val body: String?,
        val contentType: String?,
        val headers: Map<String, String>,
        val encoding: String?,
        val timeoutMs: Long
    )

    private data class HttpResult(val code: Int, val body: String, val finalUrl: String)

    private fun parseOptions(raw: Any?, url: String): HostOptions {
        val map = normalizeMap(raw)
        val headerMap = LinkedHashMap<String, String>()
        (map["headers"] as? Map<*, *>)?.forEach { (k, v) ->
            if (k != null && v != null) headerMap[k.toString()] = v.toString()
        }
        val bodyValue = map["body"]
        val bodyText = when (bodyValue) {
            null -> null
            is Map<*, *> -> bodyValue.entries.joinToString("&") { (k, v) ->
                URLEncoder.encode(k.toString(), "UTF-8") + "=" + URLEncoder.encode(v?.toString().orEmpty(), "UTF-8")
            }
            else -> bodyValue.toString()
        }
        val method = (map["method"] as? String)?.uppercase()?.takeIf { it.isNotBlank() }
            ?: if (bodyValue != null) "POST" else "GET"
        val contentType = (map["contentType"] as? String)?.takeIf { it.isNotBlank() }
            ?: (map["contentType"] as? String)
            ?: headerMap.entries.firstOrNull { it.key.equals("Content-Type", true) }?.value
            ?: if (bodyValue != null) "application/x-www-form-urlencoded; charset=UTF-8" else null
        if (bodyValue != null) headerMap.keys.removeAll { it.equals("Content-Type", true) }
        return HostOptions(
            desktop = map["desktop"] as? Boolean ?: false,
            nativeUA = map["nativeUA"] as? Boolean ?: false,
            method = method,
            body = bodyText,
            contentType = contentType,
            headers = headerMap,
            encoding = (map["encoding"] as? String)?.takeIf { it.isNotBlank() },
            timeoutMs = ((map["timeout"] as? Number)?.toLong() ?: 20_000L).coerceIn(3_000L, 60_000L)
        )
    }

    private fun buildRequest(url: String, options: HostOptions, range: String? = null): Request {
        val fixedUrl = when {
            url.startsWith("//") -> "https:$url"
            else -> url
        }
        val httpUrl = fixedUrl.toHttpUrlOrNull() ?: throw JsHostError("无效地址：$url")
        val builder = Request.Builder().url(httpUrl)
        val ua = if (options.nativeUA) renderer.userAgent()
        else if (options.desktop) WebViewRenderer.DESKTOP_UA
        else WebViewRenderer.MOBILE_UA
        builder.header("User-Agent", ua)
        builder.header(
            "Accept",
            "text/html,application/xhtml+xml,application/xml;q=0.9,application/json,application/javascript,*/*;q=0.7"
        )
        builder.header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.6")
        // 调用方显式传入的请求头（尤其是 Cloudflare 验证后绑定的真实 UA / Cookie）优先于默认值
        options.headers.forEach { (k, v) -> builder.header(k, v) }
        if (!range.isNullOrBlank()) builder.header("Range", range)
        val method = options.method
        val bodyText = options.body
        if (bodyText != null) {
            val mediaType = (options.contentType ?: "application/x-www-form-urlencoded; charset=UTF-8").toMediaTypeOrNull()
            builder.method(method, bodyText.toRequestBody(mediaType))
        } else if (method == "GET") {
            builder.get()
        } else if (method == "HEAD") {
            builder.head()
        } else {
            builder.method(method, ByteArray(0).toRequestBody(null))
        }
        return builder.build()
    }

    private fun performRequest(args: Array<Any?>, range: String? = null): HttpResult {
        val url = argStr(args, 0)
        val options = parseOptions(argMap(args, 1), url)
        val request = buildRequest(url, options, range)
        val callClient = client.newBuilder().callTimeout(options.timeoutMs, TimeUnit.MILLISECONDS).build()
        val response = try {
            callClient.newCall(request).execute()
        } catch (t: Throwable) {
            throw JsHostError(t.message ?: "网络请求失败")
        }
        response.use { resp ->
            val bytes = runCatching { resp.body?.bytes() ?: ByteArray(0) }.getOrElse {
                throw JsHostError("读取响应失败：${it.message}")
            }
            val contentType = resp.header("Content-Type")
            val text = decodeBody(bytes, contentType, options.encoding)
            return HttpResult(resp.code, text, resp.request.url.toString())
        }
    }

    private fun requestText(cx: JsContext, scope: Scriptable, args: Array<Any?>): String {
        val result = performRequest(args)
        if (result.code !in 200..299) throw JsHostError("HTTP ${result.code}", result.code)
        return result.body
    }

    private fun requestStrings(cx: JsContext, scope: Scriptable, args: Array<Any?>): Scriptable {
        val urls = (jsToKotlin(args.getOrNull(0)) as? List<*>)?.map { it?.toString().orEmpty() } ?: emptyList()
        val rawOptions = jsToKotlin(args.getOrNull(1))
        val optionList: List<Map<String, Any?>?> = when (rawOptions) {
            is List<*> -> rawOptions.map { normalizeMap(it) }
            is Map<*, *> -> urls.map { normalizeMap(rawOptions) }
            else -> urls.map { null }
        }
        val concurrency = argNumber(args, 2, 6.0).toInt().coerceIn(1, 12)
        if (urls.isEmpty()) return cx.newArray(scope, emptyArray<Any?>())
        val executor = Executors.newFixedThreadPool(min(concurrency, urls.size))
        val results = arrayOfNulls<String>(urls.size)
        try {
            val tasks = urls.mapIndexed { index, url ->
                Callable<String?> {
                    if (url.isBlank()) return@Callable null
                    runCatching {
                        val result = performRequest(arrayOf<Any?>(url, optionList.getOrNull(index)))
                        result.body.takeIf { result.code in 200..299 }
                    }.getOrNull()
                }
            }
            val futures = executor.invokeAll(tasks)
            futures.forEachIndexed { index, future ->
                results[index] = runCatching { future.get() }.getOrNull()
            }
        } finally {
            executor.shutdownNow()
        }
        return cx.newArray(scope, results as Array<Any?>)
    }

    private fun decodeBody(bytes: ByteArray, contentType: String?, forced: String?): String {
        val charsetName = forced?.takeIf { it.isNotBlank() }
            ?: CHARSET_RE.find(contentType.orEmpty())?.groupValues?.getOrNull(1)
            ?: detectMetaCharset(bytes)
            ?: "UTF-8"
        val charset = runCatching { Charset.forName(charsetName) }.getOrElse { Charsets.UTF_8 }
        return String(bytes, charset)
    }

    private fun detectMetaCharset(bytes: ByteArray): String? {
        if (bytes.isEmpty()) return null
        val head = String(bytes, 0, min(bytes.size, 4096), Charsets.ISO_8859_1)
        val name = CHARSET_RE.find(head)?.groupValues?.getOrNull(1) ?: return null
        return if (name.equals("gb2312", true)) "GBK" else name
    }

    private fun parseJsonLoose(text: String): Any? {
        val cleaned = text.trim().removePrefix("\uFEFF")
        runCatching { return JSONTokener(cleaned).nextValue() }
        val objStart = cleaned.indexOf('{')
        val arrStart = cleaned.indexOf('[')
        val start = listOf(objStart, arrStart).filter { it >= 0 }.minOrNull() ?: throw JsHostError("返回内容不是 JSON")
        val end = if (cleaned[start] == '{') cleaned.lastIndexOf('}') else cleaned.lastIndexOf(']')
        if (end <= start) throw JsHostError("返回内容不是 JSON")
        return runCatching { JSONTokener(cleaned.substring(start, end + 1)).nextValue() }
            .getOrElse { throw JsHostError("JSON 解析失败") }
    }

    private fun jsonToJs(cx: JsContext, scope: Scriptable, value: Any?): Any? = when (value) {
        null, JSONObject.NULL -> null
        is JSONObject -> {
            val obj = cx.newObject(scope)
            val keys = value.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                ScriptableObject.putProperty(obj, key, jsonToJs(cx, scope, value.opt(key)))
            }
            obj
        }
        is JSONArray -> {
            val list = ArrayList<Any?>(value.length())
            for (i in 0 until value.length()) list.add(jsonToJs(cx, scope, value.opt(i)))
            cx.newArray(scope, list.toTypedArray())
        }
        is Number -> value.toDouble()
        is Boolean, is String -> value
        else -> value.toString()
    }

    // ---------------------------------------------------------------- WebView render / sniff

    private fun renderPage(cx: JsContext, scope: Scriptable, args: Array<Any?>): Any? {
        val url = argStr(args, 0)
        val opts = args.getOrNull(1) as? Scriptable
        val desktop = opts?.let { jsGetBoolean(it, "desktop", false) } ?: false
        val nativeUA = opts?.let { jsGetBoolean(it, "nativeUA", false) } ?: false
        val timeoutMs = opts?.let { (jsToKotlin(jsGet(it, "timeout")) as? Number)?.toLong() } ?: 20_000L
        val deadline = System.currentTimeMillis() + timeoutMs.coerceIn(3_000L, 60_000L)
        val scriptProp = opts?.let { jsGet(it, "script") }
        val script = when (scriptProp) {
            null, is Undefined -> DEFAULT_HTML_SCRIPT
            is String -> scriptProp
            else -> JsContext.toString(scriptProp)
        }
        val parseFn = opts?.let { jsGet(it, "parse") } as? Function
        val session = renderer.open(url, desktop, nativeUA, sniff = false)
        var lastError: Throwable? = null
        try {
            session.awaitLoad(min(15_000L, timeoutMs))
            while (System.currentTimeMillis() <= deadline) {
                val pageValue = session.evaluate(script)
                if (pageValue.isNotEmpty()) {
                    if (parseFn == null) return pageValue
                    val parsed = try {
                        parseFn.call(cx, scope, scope, arrayOf<Any?>(pageValue))
                    } catch (t: Throwable) {
                        lastError = t
                        null
                    }
                    if (jsIsTruthy(parsed)) return parsed
                }
                Thread.sleep(600L)
            }
        } finally {
            session.close()
        }
        throw JsHostError(lastError?.message ?: "页面渲染超时，未能取得内容")
    }

    private fun sniffAudio(cx: JsContext, scope: Scriptable, args: Array<Any?>): Any? {
        val url = argStr(args, 0)
        val opts = args.getOrNull(1) as? Scriptable
        val desktop = opts?.let { jsGetBoolean(it, "desktop", false) } ?: false
        val nativeUA = opts?.let { jsGetBoolean(it, "nativeUA", false) } ?: false
        val timeoutMs = (opts?.let { (jsToKotlin(jsGet(it, "timeout")) as? Number)?.toLong() } ?: 25_000L)
            .coerceIn(3_000L, 60_000L)
        val deadline = System.currentTimeMillis() + timeoutMs
        val validateFn = opts?.let { jsGet(it, "validate") } as? Function
        val scriptProp = opts?.let { jsGet(it, "script") }
        val script = when (scriptProp) {
            null, is Undefined -> null
            is String -> scriptProp
            else -> JsContext.toString(scriptProp)
        }
        val session = renderer.open(url, desktop, nativeUA, sniff = true)
        val tested = HashSet<String>()
        var scriptRan = false
        var nextClickAt = System.currentTimeMillis() + 1_200L
        try {
            session.awaitLoad(min(15_000L, timeoutMs))
            while (System.currentTimeMillis() <= deadline) {
                val now = System.currentTimeMillis()
                if (script != null && !scriptRan) {
                    session.evaluate(script)
                    scriptRan = true
                    nextClickAt = now + 1_000L
                } else if (now >= nextClickAt) {
                    session.evaluate(SNIFF_CLICK_SCRIPT)
                    nextClickAt = now + 1_500L
                }
                val candidates = session.requests.toList()
                for (candidate in candidates) {
                    if (!tested.add(candidate)) continue
                    if (!candidate.startsWith("http")) continue
                    if (candidate == url) continue
                    if (validateFn != null) {
                        val ok = runCatching {
                            val value = validateFn.call(cx, scope, scope, arrayOf<Any?>(candidate))
                            jsIsTruthy(value)
                        }.getOrDefault(false)
                        if (ok) return candidate
                    } else if (looksLikeAudio(candidate)) {
                        return candidate
                    }
                }
                Thread.sleep(400L)
            }
        } finally {
            session.close()
        }
        throw JsHostError("未嗅探到可播放的音频地址")
    }

    private fun looksLikeAudio(url: String): Boolean {
        val lower = url.lowercase()
        return AUDIO_URL_RE.containsMatchIn(lower)
    }

    // ---------------------------------------------------------------- DOM wrapper

    private fun wrapElement(cx: JsContext, scope: Scriptable, doc: Document, element: Element?): Scriptable {
        val wrapper = cx.newObject(scope)
        val el = element
        putFunction(wrapper, "select") { cx, scope, args ->
            val selector = argStr(args, 0)
            val selected = if (el == null) emptyList() else runCatching { el.select(selector) }.getOrNull() ?: emptyList()
            cx.newArray(scope, selected.map { wrapElement(cx, scope, doc, it) as Any? }.toTypedArray())
        }
        putFunction(wrapper, "first") { cx, scope, args ->
            val selector = argStr(args, 0)
            val found = if (el == null) null else runCatching { el.selectFirst(selector) }.getOrNull()
            wrapElement(cx, scope, doc, found)
        }
        putFunction(wrapper, "byId") { cx, scope, args ->
            wrapElement(cx, scope, doc, doc.getElementById(argStr(args, 0)))
        }
        putFunction(wrapper, "exists") { _, _, _ -> el != null }
        putFunction(wrapper, "text") { _, _, _ -> el?.text() ?: "" }
        putFunction(wrapper, "ownText") { _, _, _ -> el?.ownText()?.trim() ?: "" }
        putFunction(wrapper, "attr") { _, _, args ->
            val name = argStr(args, 0)
            if (el == null || name.isBlank()) "" else el.attr(name)
        }
        putFunction(wrapper, "absUrl") { _, _, args ->
            val name = argStr(args, 0)
            if (el == null || name.isBlank()) "" else el.absUrl(name)
        }
        putFunction(wrapper, "html") { _, _, _ -> el?.html() ?: "" }
        putFunction(wrapper, "outerHtml") { _, _, _ -> el?.outerHtml() ?: "" }
        putFunction(wrapper, "tag") { _, _, _ -> el?.tagName() ?: "" }
        putFunction(wrapper, "hasClass") { _, _, args -> el?.hasClass(argStr(args, 0)) ?: false }
        putFunction(wrapper, "children") { cx, scope, _ ->
            val children = el?.children()?.map { wrapElement(cx, scope, doc, it) as Any? } ?: emptyList()
            cx.newArray(scope, children.toTypedArray())
        }
        putFunction(wrapper, "parent") { cx, scope, _ ->
            wrapElement(cx, scope, doc, el?.parent())
        }
        return wrapper
    }

    // ---------------------------------------------------------------- utils

    private fun <T> putFunction(target: Scriptable, name: String, body: (JsContext, Scriptable, Array<Any?>) -> T) {
        ScriptableObject.putProperty(target, name, object : BaseFunction() {
            override fun call(cx: JsContext, scope: Scriptable, thisObj: Scriptable, args: Array<Any?>): Any? {
                return try {
                    body(cx, scope, args)
                } catch (e: JsHostError) {
                    throwJsError(cx, scope, e.message ?: "请求失败", e.status)
                } catch (t: Throwable) {
                    throwJsError(cx, scope, t.message ?: "插件宿主调用失败")
                }
            }
        })
    }

    private fun throwJsError(cx: JsContext, scope: Scriptable, message: String, status: Int? = null): Nothing {
        val errorCtor = ScriptableObject.getProperty(scope, "Error") as? Function
        val error = errorCtor?.construct(cx, scope, arrayOf<Any?>(message)) as? Scriptable
            ?: cx.newObject(scope).also { ScriptableObject.putProperty(it, "message", message) }
        if (status != null) ScriptableObject.putProperty(error, "status", status.toDouble())
        // 直接抛 JavaScriptException 会绕过脚本内的 try/catch；通过 throwAsScriptRuntimeEx 才能被 JS 捕获为 Error 对象
        throw JsContext.throwAsScriptRuntimeEx(JavaScriptException(error, "host", 0))
    }

    private fun argStr(args: Array<Any?>, index: Int): String {
        val value = args.getOrNull(index) ?: return ""
        if (value === Undefined.instance) return ""
        return if (value is String) value else JsContext.toString(value)
    }

    private fun argNumber(args: Array<Any?>, index: Int, default: Double): Double {
        val value = args.getOrNull(index) ?: return default
        if (value === Undefined.instance) return default
        return runCatching { JsContext.toNumber(value) }.getOrDefault(default)
    }

    private fun argBoolean(args: Array<Any?>, index: Int, default: Boolean): Boolean {
        val value = args.getOrNull(index) ?: return default
        if (value === Undefined.instance) return default
        return JsContext.toBoolean(value)
    }

    private fun argMap(args: Array<Any?>, index: Int): Any? = jsToKotlin(args.getOrNull(index))

    private fun normalizeMap(raw: Any?): Map<String, Any?> {
        val map = raw as? Map<*, *> ?: return emptyMap()
        val result = LinkedHashMap<String, Any?>(map.size)
        map.forEach { (k, v) -> if (k != null) result[k.toString()] = v }
        return result
    }

    private fun prefKey(key: String): String = "$sourceId.$key"

    private fun cacheFile(name: String): File? {
        if (name.isBlank()) return null
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(120)
        if (safe.isBlank() || safe == "." || safe == "..") return null
        return File(cacheDir, safe)
    }

    private fun digestHex(algorithm: String, text: String): String {
        val digest = MessageDigest.getInstance(algorithm).digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun aesEcbDecrypt(data: String, keyHex: String): String {
        return runCatching {
            val key = keyHex.trim().chunked(2).map { it.toInt(16).toByte() }.toByteArray()
            val normalized = data.trim().replace('-', '+').replace('_', '/')
            val padded = normalized + "=".repeat((4 - normalized.length % 4) % 4)
            val encrypted = Base64.decode(padded, Base64.DEFAULT)
            val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        }.getOrDefault("")
    }

    companion object {
        private val CHARSET_RE = Regex("charset\\s*=\\s*[\"']?\\s*([A-Za-z0-9_\\-]+)", RegexOption.IGNORE_CASE)
        private val AUDIO_URL_RE = Regex("\\.(mp3|m4a|m4b|aac|flac|ogg|wav|m3u8|mp4)(\\?|$)|m3u8|audio|media|/play", RegexOption.IGNORE_CASE)
        private const val DEFAULT_HTML_SCRIPT =
            "(function(){var d=document.documentElement;return d?('<html>'+d.innerHTML+'</html>'):'';})();"
        private const val SNIFF_CLICK_SCRIPT =
            "(function(){var sels=['audio','video','.jp-play','.jp-type-single','#play','.play-btn','.play','[data-action=\"play\"]','.vjs-big-play-button','.mejs-play','button.play'];for(var i=0;i<sels.length;i++){var e=document.querySelector(sels[i]);if(e){try{e.click();}catch(x){}try{if(e.play)e.play();}catch(x){}}}return '';})();"
    }
}
