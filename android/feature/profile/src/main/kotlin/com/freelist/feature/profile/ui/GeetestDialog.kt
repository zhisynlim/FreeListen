package com.freelist.feature.profile.ui

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.freelist.domain.model.SmsCaptcha
import org.json.JSONObject

/** 喜马拉雅登录使用的极验 v4 captcha_id（与 XMGO 一致） */
internal const val XIMALAYA_CAPTCHA_ID = "3723312ce42a04b5c0b40e605a882037"

/**
 * 极验 v4（Geetest）滑块验证对话框：
 * 在 WebView 中加载官方 gt4.js，完成验证后取回 captcha_id / lot_number /
 * pass_token / gen_time / captcha_output 五个字段，供短信验证码接口使用。
 */
@Composable
internal fun GeetestCaptchaDialog(
    onDismiss: () -> Unit,
    onSuccess: (SmsCaptcha) -> Unit
) {
    var status by remember { mutableStateOf("正在加载安全验证…") }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var handled by remember { mutableStateOf(false) }
    val webViewRef = remember { mutableStateOf<WebView?>(null) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val successCallback by rememberUpdatedState(onSuccess)
    val dismissCallback by rememberUpdatedState(onDismiss)

    fun handleEvent(kind: String, payload: String) {
        if (handled) return
        when (kind) {
            "ready" -> {
                loading = false
                status = "请完成滑块验证"
            }

            "success" -> {
                val captcha = parseCaptcha(payload)
                if (captcha == null) {
                    failed = true
                    loading = false
                    status = "安全验证结果无效，请重试"
                } else {
                    handled = true
                    loading = false
                    successCallback(captcha)
                    dismissCallback()
                }
            }

            "error" -> {
                loading = false
                failed = true
                status = "安全验证加载失败，请检查网络后重试"
            }

            "close" -> Unit
        }
    }

    Dialog(
        onDismissRequest = { if (!handled) dismissCallback() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Column(modifier = Modifier.padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "安全验证",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { if (!handled) dismissCallback() }) {
                        Icon(Icons.Rounded.Close, contentDescription = "关闭")
                    }
                }
                Text(
                    text = status,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(400.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (loading) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                    }
                    if (failed) {
                        TextButton(onClick = {
                            failed = false
                            loading = true
                            status = "正在加载安全验证…"
                            reloadKey++
                        }) { Text("重新加载") }
                    }
                    if (!failed) {
                        key(reloadKey) {
                            AndroidView(
                                modifier = Modifier.fillMaxSize(),
                                factory = { context ->
                                    createCaptchaWebView(context).also { web ->
                                        web.addJavascriptInterface(
                                            CaptchaBridge { kind, payload ->
                                                mainHandler.post { handleEvent(kind, payload) }
                                            },
                                            "XmlyAndroidBridge"
                                        )
                                        web.webViewClient = WebViewClient()
                                        web.webChromeClient = WebChromeClient()
                                        web.loadDataWithBaseURL(
                                            "https://www.ximalaya.com/",
                                            captchaHtml(),
                                            "text/html",
                                            "utf-8",
                                            null
                                        )
                                        webViewRef.value = web
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef.value?.let { web ->
                runCatching {
                    web.stopLoading()
                    web.loadUrl("about:blank")
                    web.removeJavascriptInterface("XmlyAndroidBridge")
                    web.destroy()
                }
            }
            webViewRef.value = null
        }
    }
}

internal class CaptchaBridge(private val onEvent: (String, String) -> Unit) {
    @JavascriptInterface
    fun postMessage(kind: String, payload: String) {
        onEvent(kind ?: "", payload ?: "")
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createCaptchaWebView(context: android.content.Context): WebView =
    WebView(context).apply {
        setBackgroundColor(AndroidColor.TRANSPARENT)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.setSupportZoom(false)
        settings.builtInZoomControls = false
        settings.mediaPlaybackRequiresUserGesture = false
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
    }

private fun parseCaptcha(payload: String): SmsCaptcha? {
    return runCatching {
        val obj = JSONObject(payload)
        val captcha = SmsCaptcha(
            captchaId = obj.optString("captcha_id"),
            lotNumber = obj.optString("lot_number"),
            passToken = obj.optString("pass_token"),
            genTime = obj.optString("gen_time"),
            captchaOutput = obj.optString("captcha_output")
        )
        val fields = captcha.toFieldMap().values
        val valid = fields.all { it.isNotBlank() && it.length <= 8192 } &&
            captcha.captchaId.equals(XIMALAYA_CAPTCHA_ID, ignoreCase = true)
        if (valid) captcha else null
    }.getOrNull()
}

/** 极验 v4 WebView 页面（参考 XMGO geetest_dialog.dart 的 _html()） */
private fun captchaHtml(): String = """
<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no">
<meta http-equiv="Content-Security-Policy" content="default-src https: data: blob:; script-src 'unsafe-inline' 'unsafe-eval' https:; connect-src https: wss:; img-src data: blob: https:; style-src 'unsafe-inline' https:; font-src data: https:; frame-src https:; media-src https: data: blob:; worker-src blob: https:; object-src 'none'; base-uri 'none'; form-action 'none'">
<style>
  html,body{margin:0;padding:0;width:100%;height:100%;background:transparent;overflow:hidden;}
  body{font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;color:#49454F;}
  #wrap{width:100%;height:100%;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:12px;padding:0 8px;box-sizing:border-box;}
  .geetest_holder,.geetest_box,.geetest_panel{max-width:100%;}
  #verify{padding:10px 22px;border:none;border-radius:20px;background:#6750A4;color:#fff;font-size:14px;}
  #hint{font-size:12px;text-align:center;color:#79747E;margin:0;}
</style>
</head>
<body>
<div id="wrap">
  <p id="hint">完成下方滑块验证后将自动继续</p>
  <button id="verify" type="button" hidden>开始验证</button>
</div>
<script>
(function () {
  var CAPTCHA_ID = "$XIMALAYA_CAPTCHA_ID";
  var done = false;
  function emit(kind, value) {
    try {
      if (value === undefined || value === null) {
        window.XmlyAndroidBridge.postMessage(kind, "");
      } else {
        window.XmlyAndroidBridge.postMessage(kind, JSON.stringify(value));
      }
    } catch (e) {}
  }
  function fail() {
    if (done) return;
    emit("error", null);
  }
  function start() {
    if (typeof initGeetest4 !== "function") { fail(); return; }
    try {
      initGeetest4({
        captchaId: CAPTCHA_ID,
        product: "bind",
        language: "zho",
        protocol: "https://",
        onError: fail,
        offlineCb: fail
      }, function (captcha) {
        captcha.onReady(function () {
          var btn = document.getElementById("verify");
          btn.hidden = false;
          btn.onclick = function () { captcha.showCaptcha(); };
          emit("ready", null);
          try { captcha.showCaptcha(); } catch (e) {}
        }).onSuccess(function () {
          if (done) return;
          var v = captcha.getValidate();
          if (!v) { fail(); return; }
          var out = {
            captcha_id: CAPTCHA_ID,
            lot_number: v.lot_number,
            pass_token: v.pass_token,
            gen_time: v.gen_time,
            captcha_output: v.captcha_output
          };
          if (!out.lot_number || !out.pass_token || !out.gen_time || !out.captcha_output) { fail(); return; }
          done = true;
          emit("success", out);
        }).onError(function () { fail(); }).onClose(function () { emit("close", null); });
      });
    } catch (e) { fail(); }
  }
  var s = document.createElement("script");
  s.src = "https://static.geetest.com/v4/gt4.js";
  s.async = true;
  s.onload = start;
  s.onerror = fail;
  document.head.appendChild(s);
})();
</script>
</body>
</html>
""".trimIndent()