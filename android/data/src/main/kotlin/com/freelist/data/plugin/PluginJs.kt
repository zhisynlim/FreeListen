package com.freelist.data.plugin

import org.mozilla.javascript.Context as JsContext
import org.mozilla.javascript.NativeArray
import org.mozilla.javascript.Scriptable
import org.mozilla.javascript.ScriptableObject
import org.mozilla.javascript.Undefined

/** JS 值 → Kotlin 基础类型（Map / List / String / Number / Boolean / null），用于把插件返回值映射为领域模型 */
internal fun jsToKotlin(value: Any?, depth: Int = 0): Any? {
    if (value == null || value === Undefined.instance || value === Scriptable.NOT_FOUND) return null
    if (depth > 8) return null
    if (value is NativeArray) {
        val len = value.length.toInt().coerceIn(0, 5000)
        val list = ArrayList<Any?>(len)
        for (i in 0 until len) list.add(jsToKotlin(value.get(i, value), depth + 1))
        return list
    }
    if (value is Scriptable) {
        val map = LinkedHashMap<String, Any?>()
        for (id in value.ids) {
            val key = JsContext.toString(id)
            map[key] = jsToKotlin(ScriptableObject.getProperty(value, key), depth + 1)
        }
        return map
    }
    return value
}

internal fun jsGet(obj: Scriptable, key: String): Any? {
    val value = ScriptableObject.getProperty(obj, key)
    return if (value === Scriptable.NOT_FOUND) null else value
}

internal fun jsGetString(obj: Scriptable, key: String): String {
    val value = jsGet(obj, key) ?: return ""
    if (value === Undefined.instance) return ""
    return if (value is String) value else JsContext.toString(value)
}

internal fun jsGetBoolean(obj: Scriptable, key: String, default: Boolean = false): Boolean {
    val value = jsGet(obj, key) ?: return default
    if (value === Undefined.instance) return default
    return JsContext.toBoolean(value)
}

internal fun jsIsTruthy(value: Any?): Boolean {
    if (value == null || value === Undefined.instance || value === Scriptable.NOT_FOUND) return false
    return when (value) {
        is Boolean -> value
        is String -> value.isNotEmpty()
        is Number -> value.toDouble() != 0.0 && !value.toDouble().isNaN()
        else -> true
    }
}

internal fun toJsArg(value: Any?, cx: JsContext, scope: Scriptable): Any? = when (value) {
    null -> null
    is String, is Boolean, is Double -> value
    is Int -> value.toDouble()
    is Long -> value.toDouble()
    is Float -> value.toDouble()
    else -> JsContext.javaToJS(value, scope)
}

/** 宿主提供给所有脚本的全局辅助函数（与 ShunSources 宿主约定一致） */
internal const val PLUGIN_HELPERS_JS = """
function __pluginPath(obj, path) {
  if (obj === null || obj === undefined) return undefined;
  if (path === null || path === undefined || path === '') return obj;
  var parts = String(path).split('.');
  var cur = obj;
  for (var i = 0; i < parts.length; i++) {
    if (cur === null || cur === undefined) return undefined;
    cur = cur[parts[i]];
  }
  return cur;
}
function at(obj, path) {
  var v = __pluginPath(obj, path);
  return v === undefined ? null : v;
}
function str(obj, path) {
  var v = __pluginPath(obj, path);
  if (v === null || v === undefined) return '';
  return String(v);
}
function int(obj, path, def) {
  var v = __pluginPath(obj, path);
  var n = parseInt(v, 10);
  if (isNaN(n)) return def === undefined ? 0 : def;
  return n;
}
function items(obj, path) {
  var v = __pluginPath(obj, path);
  return Array.isArray(v) ? v : [];
}
function regexInt(text, re, def) {
  try {
    var m = re.exec(String(text === null || text === undefined ? '' : text));
    var n = m && m[1] !== null && m[1] !== undefined ? parseInt(m[1], 10) : NaN;
    if (isNaN(n)) return def === undefined ? 0 : def;
    return n;
  } catch (e) {
    return def === undefined ? 0 : def;
  }
}
function parseJson(text) {
  try { return JSON.parse(String(text)); } catch (e) { return null; }
}
"""

internal fun Any?.asStringMap(): Map<String, Any?> {
    val map = this as? Map<*, *> ?: return emptyMap()
    val result = LinkedHashMap<String, Any?>(map.size)
    map.forEach { (k, v) -> if (k != null) result[k.toString()] = v }
    return result
}

internal fun Any?.asListAny(): List<Any?> = this as? List<*> ?: emptyList()

internal fun Map<String, Any?>.str(key: String): String = this[key]?.toString().orEmpty()

internal fun Map<String, Any?>.bool(key: String, default: Boolean = true): Boolean =
    this[key] as? Boolean ?: default
