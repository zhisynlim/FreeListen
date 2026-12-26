package com.freelist.data.plugin

import android.content.Context
import com.freelist.domain.model.InstalledPlugin
import com.freelist.domain.repository.ResolvedAudio
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.javascript.BaseFunction
import org.mozilla.javascript.Context as JsContext
import org.mozilla.javascript.Function
import org.mozilla.javascript.JavaScriptException
import org.mozilla.javascript.Scriptable
import org.mozilla.javascript.ScriptableObject
import timber.log.Timber
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

internal data class PluginManifest(
    val name: String,
    val version: String,
    val author: String,
    val description: String,
    val scripts: List<String>
)

data class PluginSourceInfo(
    val id: String,
    val pluginId: String,
    val pluginName: String,
    val name: String,
    val url: String,
    val group: String,
    val description: String,
    val multipleEpisodePages: Boolean,
    val hasSearch: Boolean,
    val hasCategoryMenus: Boolean,
    val hasCategoryPage: Boolean,
    val hasAudio: Boolean
)

data class PluginBook(
    val sourceId: String,
    val sourceName: String,
    val pluginName: String,
    val bookUrl: String,
    val title: String,
    val coverUrl: String?,
    val author: String?,
    val intro: String?,
    val status: String?
)

data class PluginEpisode(
    val title: String,
    val url: String,
    val isFree: Boolean
)

data class PluginBookDetail(
    val title: String?,
    val author: String?,
    val intro: String?,
    val coverUrl: String?,
    val status: String?,
    val episodes: List<PluginEpisode>
)

internal class PluginSourceHandle(
    val runtime: PluginRuntime,
    val source: Scriptable,
    val info: PluginSourceInfo
)

internal class PluginRuntime(
    val id: String,
    val dir: File,
    val manifest: PluginManifest,
    private val hostFactory: (String) -> PluginHost
) {
    val lock = Any()
    lateinit var scope: Scriptable
        private set
    val sources = LinkedHashMap<String, PluginSourceHandle>()
    private val logs = ArrayDeque<String>()
    private val sourceIdsInOrder = ArrayList<String>()

    fun load(onSource: (PluginSourceHandle) -> Unit) {
        synchronized(lock) {
            val cx = JsContext.enter()
            var lastError: Throwable? = null
            try {
                cx.optimizationLevel = -1
                cx.languageVersion = JsContext.VERSION_ES6
                val global = cx.initStandardObjects()
                scope = global
                cx.evaluateString(global, PLUGIN_HELPERS_JS, "helpers.js", 1, null)
                val registerFunction = object : BaseFunction() {
                    override fun call(cx: JsContext, scope: Scriptable, thisObj: Scriptable, args: Array<Any?>): Any? {
                        val source = args.getOrNull(0) as? Scriptable ?: return null
                        val info = buildSourceInfo(source, cx) ?: return null
                        val host = hostFactory(info.id).build(cx, global)
                        ScriptableObject.putProperty(source, "host", host)
                        val handle = PluginSourceHandle(this@PluginRuntime, source, info)
                        if (sources.containsKey(info.id)) {
                            // 同一插件包内 ID 冲突时保留先注册的源，避免后面的匿名覆盖
                            return source
                        }
                        sources[info.id] = handle
                        sourceIdsInOrder.add(info.id)
                        onSource(handle)
                        return source
                    }
                }
                ScriptableObject.putProperty(global, "registerSource", registerFunction)
                for (script in manifest.scripts) {
                    val file = File(dir, script)
                    if (!file.isFile) continue
                    try {
                        cx.evaluateString(global, file.readText(), script, 1, null)
                    } catch (t: Throwable) {
                        lastError = t
                        appendLog("脚本 $script 加载失败：${jsErrorMessage(t)}")
                        Timber.tag("Plugin").w(t, "脚本 %s 加载失败", script)
                    }
                }
            } finally {
                JsContext.exit()
            }
            if (sources.isEmpty() && lastError != null) throw lastError
        }
    }

    private fun buildSourceInfo(source: Scriptable, cx: JsContext): PluginSourceInfo? {
        val name = jsGetString(source, "name").trim()
        if (name.isBlank()) return null
        val rawId = jsGetString(source, "id").trim()
        val url = jsGetString(source, "url").trim()
        val id = rawId.ifBlank { "src_" + sha1Hex("$name|$url|${manifest.name}").take(16) }
        return PluginSourceInfo(
            id = id,
            pluginId = this.id,
            pluginName = manifest.name,
            name = name,
            url = url,
            group = jsGetString(source, "group").trim(),
            description = jsGetString(source, "description").trim(),
            multipleEpisodePages = jsGetBoolean(source, "multipleEpisodePages", false),
            hasSearch = jsGet(source, "search") is Function,
            hasCategoryMenus = jsGet(source, "categoryMenus") is Function,
            hasCategoryPage = jsGet(source, "categoryPage") is Function,
            hasAudio = jsGet(source, "audio") is Function
        )
    }

    fun invoke(handle: PluginSourceHandle, method: String, args: List<Any?>): Any? {
        synchronized(lock) {
            val cx = JsContext.enter()
            try {
                cx.optimizationLevel = -1
                cx.languageVersion = JsContext.VERSION_ES6
                val fn = jsGet(handle.source, method) as? Function ?: return null
                val jsArgs = args.map { toJsArg(it, cx, scope) }.toTypedArray()
                return fn.call(cx, scope, handle.source, jsArgs)
            } finally {
                JsContext.exit()
            }
        }
    }

    fun appendLog(message: String) {
        synchronized(logs) {
            logs.addLast(message.take(500))
            while (logs.size > 80) logs.removeFirst()
        }
    }
}

@Singleton
class PluginManager @Inject constructor(
    @ApplicationContext private val context: Context,
    baseClient: OkHttpClient
) {
    private val pluginRoot = File(context.filesDir, "plugins")
    private val prefs = context.getSharedPreferences("plugin_prefs", Context.MODE_PRIVATE)
    private val renderer by lazy { WebViewRenderer(context) }
    private val client: OkHttpClient = baseClient.newBuilder()
        .cookieJar(WebViewCookieJar(renderer))
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(40, TimeUnit.SECONDS)
        .build()

    private val lock = Any()
    @Volatile
    private var loaded = false
    private val runtimes = LinkedHashMap<String, PluginRuntime>()
    private val sourceIndex = LinkedHashMap<String, PluginSourceHandle>()
    private val _plugins = MutableStateFlow<List<InstalledPlugin>>(emptyList())
    val plugins: StateFlow<List<InstalledPlugin>> = _plugins.asStateFlow()

    fun ensureLoaded() {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            pluginRoot.mkdirs()
            pluginRoot.listFiles()
                ?.filter { it.isDirectory && !it.name.endsWith(".tmp") }
                ?.sortedBy { it.name }
                ?.forEach { dir -> runCatching { loadRuntimeFromDir(dir) }.onFailure { Timber.tag("Plugin").w(it, "加载插件目录失败：%s", dir.name) } }
            loaded = true
            publishLocked()
        }
    }

    private fun loadRuntimeFromDir(dir: File, strict: Boolean = false): PluginRuntime {
        val manifestFile = File(dir, "manifest.json")
        if (!manifestFile.isFile) throw IllegalStateException("插件缺少 manifest.json")
        val json = JSONObject(manifestFile.readText())
        val scripts = ArrayList<String>()
        val arr = json.optJSONArray("scripts")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val s = arr.optString(i).trim().trimStart('/')
                if (s.isNotBlank() && !s.contains("..")) scripts.add(s)
            }
        }
        if (scripts.isEmpty()) {
            dir.listFiles()?.filter { it.isFile && it.name.endsWith(".js") }?.sortedBy { it.name }?.forEach { scripts.add(it.name) }
        }
        val name = json.optString("name").trim().ifBlank { dir.name }
        val manifest = PluginManifest(
            name = name,
            version = json.optString("version").trim().ifBlank { "1.0" },
            author = json.optString("author").trim(),
            description = json.optString("description").trim(),
            scripts = scripts
        )
        val id = pluginIdFor(name)
        val existing = runtimes.remove(id)
        existing?.let { old -> old.sources.keys.forEach { sourceIndex.remove(it) } }
        val runtime = PluginRuntime(id, dir, manifest) { sourceId ->
            PluginHost(
                context = context,
                client = client,
                prefs = prefs,
                renderer = renderer,
                cacheDir = File(dir, "cache/$sourceId"),
                sourceId = sourceId,
                logSink = { message -> Timber.tag("Plugin").d("[%s] %s", sourceId, message) }
            )
        }
        val handles = ArrayList<PluginSourceHandle>()
        try {
            runtime.load { handle -> handles.add(handle) }
        } catch (t: Throwable) {
            if (strict) throw t
            Timber.tag("Plugin").w(t, "插件 %s 的脚本全部加载失败", manifest.name)
            return runtime.also { runtimes[id] = it }
        }
        runtimes[id] = runtime
        handles.forEach { sourceIndex[it.info.id] = it }
        if (strict && runtime.sources.isEmpty()) {
            runtimes.remove(id)
            throw IllegalStateException("插件未注册任何可用的听书源")
        }
        return runtime
    }

    private fun publishLocked() {
        _plugins.value = runtimes.values.map { rt ->
            InstalledPlugin(
                id = rt.id,
                name = rt.manifest.name,
                version = rt.manifest.version,
                author = rt.manifest.author.takeIf { it.isNotBlank() },
                description = rt.manifest.description.takeIf { it.isNotBlank() },
                sourceCount = rt.sources.size,
                enabledSourceCount = rt.sources.size
            )
        }
    }

    fun sources(): List<PluginSourceInfo> {
        ensureLoaded()
        return synchronized(lock) { sourceIndex.values.map { it.info } }
    }

    fun sourceCount(): Int = synchronized(lock) { sourceIndex.size }

    /**
     * 从 ZIP 字节安装 ShunSources 格式插件（manifest.json + JS 脚本）。
     * 抛出带中文说明的异常，由仓库层转换为 Result。
     */
    fun installZip(bytes: ByteArray, fallbackName: String? = null): InstalledPlugin {
        ensureLoaded()
        if (!isZipBytes(bytes)) throw IllegalArgumentException("不是有效的 ZIP 插件包")
        val entries = readZipEntries(bytes)
        if (entries.isEmpty()) throw IllegalArgumentException("插件包为空")
        val manifestEntry = entries.keys
            .filter { it.substringAfterLast('/').equals("manifest.json", ignoreCase = true) }
            .minByOrNull { it.count { ch -> ch == '/' } }
        var name = fallbackName?.trim()?.removeSuffix(".zip")?.takeIf { it.isNotBlank() } ?: "导入插件"
        var version = "1.0"
        var author = ""
        var description = ""
        var basePath = ""
        val listedScripts = ArrayList<String>()
        val manifestBytes = manifestEntry?.let { entries[it] }
        if (manifestBytes != null) {
            val json = runCatching { JSONObject(String(manifestBytes, Charsets.UTF_8)) }
                .getOrElse { throw IllegalArgumentException("插件 manifest.json 格式不正确") }
            basePath = manifestEntry.substringBeforeLast('/', "")
            name = json.optString("name").trim().ifBlank { name }
            version = json.optString("version").trim().ifBlank { "1.0" }
            author = json.optString("author").trim()
            description = json.optString("description").trim()
            val arr = json.optJSONArray("scripts")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i).trim().replace('\\', '/').removePrefix("./").trimStart('/')
                    if (s.isNotBlank()) listedScripts.add(s)
                }
            }
        } else {
            val jsEntries = entries.keys.filter { it.endsWith(".js", ignoreCase = true) }
            if (jsEntries.isEmpty()) throw IllegalArgumentException("插件包中没有 JS 脚本或 manifest.json")
            basePath = jsEntries.minByOrNull { it.count { ch -> ch == '/' } }?.substringBeforeLast('/', "") ?: ""
        }

        fun resolveEntry(relative: String): String? {
            val clean = relative.replace('\\', '/').trimStart('/')
            val prefix = if (basePath.isBlank()) "" else "$basePath/"
            val direct = prefix + clean
            return when {
                entries.containsKey(direct) -> direct
                entries.containsKey(clean) -> clean
                else -> entries.keys.firstOrNull { it == direct || it.endsWith("/$direct") || it.endsWith("/$clean") }
            }
        }

        val scripts = ArrayList<String>()
        val scriptFiles = LinkedHashMap<String, ByteArray>()
        for (listed in listedScripts) {
            val key = resolveEntry(listed) ?: continue
            val safeRelative = key.removePrefix(if (basePath.isBlank()) "" else "$basePath/").trimStart('/')
            if (safeRelative.isBlank() || safeRelative.contains("..")) continue
            if (scripts.contains(safeRelative)) continue
            scripts.add(safeRelative)
            scriptFiles[safeRelative] = entries.getValue(key)
        }
        if (scripts.isEmpty()) {
            for ((key, data) in entries) {
                if (!key.endsWith(".js", ignoreCase = true)) continue
                val prefix = if (basePath.isBlank()) "" else "$basePath/"
                val relative = if (key.startsWith(prefix)) key.removePrefix(prefix) else key
                if (relative.isBlank() || relative.contains("..") || scripts.contains(relative)) continue
                scripts.add(relative)
                scriptFiles[relative] = data
            }
        }
        if (scripts.isEmpty()) throw IllegalArgumentException("插件包中没有可执行的 JS 脚本")

        val id = pluginIdFor(name)
        val dirName = sanitizeFileName(name).take(36) + "_" + id.take(6)
        val dir = File(pluginRoot, dirName)
        val tmp = File(pluginRoot, "$dirName.tmp")
        tmp.deleteRecursively()
        tmp.mkdirs()
        try {
            val manifestJson = JSONObject().apply {
                put("name", name)
                put("version", version)
                put("author", author)
                put("description", description)
                put("scripts", JSONArray(scripts))
            }.toString()
            File(tmp, "manifest.json").writeText(manifestJson)
            scripts.forEach { relative ->
                val out = File(tmp, relative)
                out.parentFile?.mkdirs()
                out.writeBytes(scriptFiles.getValue(relative))
            }
        } catch (t: Throwable) {
            tmp.deleteRecursively()
            throw IllegalArgumentException("写入插件文件失败：${t.message}")
        }

        synchronized(lock) {
            val old = runtimes.remove(id)
            old?.sources?.keys?.forEach { sourceIndex.remove(it) }
            dir.deleteRecursively()
            if (!tmp.renameTo(dir)) {
                runCatching { tmp.copyRecursively(dir, overwrite = true) }
                tmp.deleteRecursively()
            }
            val runtime = try {
                loadRuntimeFromDir(dir, strict = true)
            } catch (t: Throwable) {
                runtimes.remove(id)
                dir.deleteRecursively()
                publishLocked()
                throw IllegalArgumentException("插件加载失败：${jsErrorMessage(t)}")
            }
            publishLocked()
            return InstalledPlugin(
                id = runtime.id,
                name = runtime.manifest.name,
                version = runtime.manifest.version,
                author = runtime.manifest.author.takeIf { it.isNotBlank() },
                description = runtime.manifest.description.takeIf { it.isNotBlank() },
                sourceCount = runtime.sources.size,
                enabledSourceCount = runtime.sources.size
            )
        }
    }

    fun uninstall(pluginId: String) {
        ensureLoaded()
        synchronized(lock) {
            val runtime = runtimes.remove(pluginId) ?: return
            runtime.sources.keys.forEach { sourceIndex.remove(it) }
            runCatching { runtime.dir.deleteRecursively() }
            publishLocked()
        }
    }

    private fun acquire(sourceId: String): PluginSourceHandle {
        ensureLoaded()
        return synchronized(lock) { sourceIndex[sourceId] } ?: throw IllegalStateException("插件源不存在或已被移除")
    }

    suspend fun searchAll(keyword: String): List<PluginBook> {
        val list = sources().filter { it.hasSearch }
        if (list.isEmpty()) return emptyList()
        return withContext(Dispatchers.IO) {
            val semaphore = Semaphore(4)
            coroutineScope {
                list.map { info ->
                    async {
                        semaphore.withPermit {
                            runCatching { searchSource(info.id, keyword, 1) }.getOrDefault(emptyList())
                        }
                    }
                }.awaitAll().flatten()
            }
        }
    }

    suspend fun browseHot(limitSources: Int = 8, perSource: Int = 8): List<PluginBook> {
        val list = sources().filter { it.hasCategoryMenus && it.hasCategoryPage }.take(limitSources)
        if (list.isEmpty()) return emptyList()
        return withContext(Dispatchers.IO) {
            val semaphore = Semaphore(4)
            coroutineScope {
                list.map { info ->
                    async {
                        semaphore.withPermit {
                            runCatching { browseSource(info.id, perSource) }.getOrDefault(emptyList())
                        }
                    }
                }.awaitAll().flatten()
            }
        }
    }

    private fun searchSource(sourceId: String, keyword: String, page: Int): List<PluginBook> {
        val handle = acquire(sourceId)
        if (!handle.info.hasSearch) return emptyList()
        val raw = handle.runtime.invoke(handle, "search", listOf(keyword, page))
        val map = jsToKotlin(raw).asStringMap()
        return map["books"].asListAny().mapNotNull { toBook(handle.info, it) }
    }

    private fun browseSource(sourceId: String, limit: Int): List<PluginBook> {
        val handle = acquire(sourceId)
        val menus = jsToKotlin(handle.runtime.invoke(handle, "categoryMenus", emptyList())).asListAny()
        var firstTabUrl = ""
        outer@ for (menuRaw in menus) {
            val menu = menuRaw.asStringMap()
            for (tabRaw in menu["tabs"].asListAny()) {
                val url = tabRaw.asStringMap().str("url").trim()
                if (url.isNotBlank()) {
                    firstTabUrl = url
                    break@outer
                }
            }
        }
        if (firstTabUrl.isBlank()) return emptyList()
        val pageRaw = handle.runtime.invoke(handle, "categoryPage", listOf(firstTabUrl))
        val page = jsToKotlin(pageRaw).asStringMap()
        return page["books"].asListAny().mapNotNull { toBook(handle.info, it) }.take(limit)
    }

    private fun toBook(info: PluginSourceInfo, raw: Any?): PluginBook? {
        val map = raw.asStringMap()
        val bookUrl = map.str("bookUrl").trim()
        if (bookUrl.isBlank()) return null
        val title = map.str("title").trim().ifBlank { "未命名" }
        val author = map.str("author").trim().ifBlank { map.str("artist").trim() }
        return PluginBook(
            sourceId = info.id,
            sourceName = info.name,
            pluginName = info.pluginName,
            bookUrl = bookUrl,
            title = title,
            coverUrl = map.str("coverUrl").trim().ifBlank { null },
            author = author.ifBlank { null },
            intro = map.str("intro").trim().ifBlank { null },
            status = map.str("status").trim().ifBlank { null }
        )
    }

    suspend fun bookDetail(sourceId: String, bookUrl: String, loadEpisodes: Boolean, loadFullPages: Boolean): PluginBookDetail {
        return withContext(Dispatchers.IO) {
            val handle = acquire(sourceId)
            val raw = handle.runtime.invoke(handle, "bookDetail", listOf(bookUrl, loadEpisodes, loadFullPages))
            val map = jsToKotlin(raw).asStringMap()
            val episodes = ArrayList<PluginEpisode>()
            if (loadEpisodes) {
                for (epRaw in map["episodes"].asListAny()) {
                    val ep = epRaw.asStringMap()
                    val epUrl = ep.str("url").trim()
                    if (epUrl.isBlank()) continue
                    episodes.add(
                        PluginEpisode(
                            title = ep.str("title").trim().ifBlank { "第 ${episodes.size + 1} 集" },
                            url = epUrl,
                            isFree = ep.bool("isFree", true)
                        )
                    )
                }
            }
            PluginBookDetail(
                title = map.str("title").trim().ifBlank { null },
                author = map.str("author").trim().ifBlank { map.str("artist").trim().ifBlank { null } },
                intro = map.str("intro").trim().ifBlank { null },
                coverUrl = map.str("coverUrl").trim().ifBlank { null },
                status = map.str("status").trim().ifBlank { null },
                episodes = episodes
            )
        }
    }

    suspend fun resolveAudio(sourceId: String, episodeUrl: String): ResolvedAudio {
        return withContext(Dispatchers.IO) {
            val handle = acquire(sourceId)
            if (!handle.info.hasAudio) {
                val direct = episodeUrl.trim()
                if (!direct.startsWith("http")) throw IllegalStateException("该插件源没有提供音频解析方法")
                return@withContext ResolvedAudio(direct)
            }
            val raw = handle.runtime.invoke(handle, "audio", listOf(episodeUrl))
            var audioUrl = ""
            val headers = LinkedHashMap<String, String>()
            when (raw) {
                null -> audioUrl = ""
                is Scriptable -> {
                    val map = jsToKotlin(raw).asStringMap()
                    audioUrl = map.str("url").trim()
                    map["headers"].asStringMap().forEach { (k, v) ->
                        if (k.isNotBlank() && v != null) headers[k] = v.toString()
                    }
                }
                else -> audioUrl = JsContext.toString(raw).trim()
            }
            if (audioUrl.startsWith("//")) audioUrl = "https:$audioUrl"
            if (!audioUrl.startsWith("http")) {
                throw IllegalStateException("插件源未返回有效的音频地址")
            }
            // 部分源会按音频地址返回 Referer / Cookie 等请求头
            val extra = handle.runtime.invoke(handle, "audioHeaders", listOf(audioUrl))
            jsToKotlin(extra).asStringMap().forEach { (k, v) ->
                if (k.isNotBlank() && v != null) headers[k] = v.toString()
            }
            headers.keys.removeAll { it.equals("X-Media-Type", true) || it.equals("Content-Type", true) }
            ResolvedAudio(audioUrl, headers)
        }
    }

    // ---------------------------------------------------------------- zip / manifest / utils

    private fun readZipEntries(bytes: ByteArray): LinkedHashMap<String, ByteArray> {
        if (bytes.size > MAX_PLUGIN_ZIP_BYTES) throw IllegalArgumentException("插件包过大（超过 12MB）")
        val out = LinkedHashMap<String, ByteArray>()
        var total = 0L
        var count = 0
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                if (entry.isDirectory) continue
                if (++count > 200) throw IllegalArgumentException("插件包文件数量过多")
                val name = entry.name.replace('\\', '/').trimStart('/')
                if (name.isBlank() || name.contains("..") || name.startsWith("/")) {
                    zis.closeEntry()
                    continue
                }
                val buffer = ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                while (true) {
                    val n = zis.read(chunk)
                    if (n < 0) break
                    total += n
                    if (total > MAX_PLUGIN_UNCOMPRESSED_BYTES) throw IllegalArgumentException("插件解压后体积过大")
                    buffer.write(chunk, 0, n)
                }
                if (buffer.size() <= MAX_PLUGIN_SINGLE_FILE_BYTES) out[name] = buffer.toByteArray()
                zis.closeEntry()
            }
        }
        return out
    }

    companion object {
        private const val MAX_PLUGIN_ZIP_BYTES = 12 * 1024 * 1024
        private const val MAX_PLUGIN_UNCOMPRESSED_BYTES = 20 * 1024 * 1024
        private const val MAX_PLUGIN_SINGLE_FILE_BYTES = 4 * 1024 * 1024

        fun isZipBytes(bytes: ByteArray): Boolean =
            bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
                (bytes[2] == 0x03.toByte() || bytes[2] == 0x05.toByte() || bytes[2] == 0x07.toByte())

        private fun pluginIdFor(name: String): String = "plg_" + sha1Hex(name).take(16)

        private fun sanitizeFileName(name: String): String {
            val cleaned = name.replace(Regex("[^A-Za-z0-9_\\-\\u4e00-\\u9fa5]"), "_").trim('_')
            return cleaned.ifBlank { "plugin" }
        }

    }
}

private fun sha1Hex(text: String): String {
    val digest = MessageDigest.getInstance("SHA-1").digest(text.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }
}

internal fun jsErrorMessage(t: Throwable): String {
    val raw = when (t) {
        is JavaScriptException -> {
            val value = t.value
            if (value is Scriptable) {
                jsGetString(value, "message").ifBlank { JsContext.toString(value) }
            } else {
                value?.toString().orEmpty()
            }
        }
        is org.mozilla.javascript.WrappedException -> jsErrorMessage(t.wrappedException)
        else -> t.message.orEmpty()
    }
    return raw.trim().ifBlank { "插件执行失败" }
}

private class WebViewCookieJar(private val renderer: WebViewRenderer) : CookieJar {
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        cookies.forEach { cookie -> renderer.setCookie(url.toString(), cookie.toString()) }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val header = renderer.cookieHeader(url.toString())
        if (header.isBlank()) return emptyList()
        return header.split(";").mapNotNull { part ->
            val trimmed = part.trim()
            if (trimmed.isEmpty()) null else runCatching { Cookie.parse(url, trimmed) }.getOrNull()
        }
    }
}
