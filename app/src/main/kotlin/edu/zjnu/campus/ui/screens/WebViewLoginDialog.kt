package edu.zjnu.campus.ui.screens

import android.annotation.SuppressLint
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import edu.zjnu.campus.core.CampusConstants
import edu.zjnu.campus.core.Redactor
import edu.zjnu.campus.core.WrdVpn
import edu.zjnu.campus.ui.theme.CampusTheme
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private const val PORTAL_CHECK_JS = """
(function(){
  var t = document.title || '';
  var hasNav = !!document.querySelector('.wrdvpn-navbar__user');
  var txt = document.body ? (document.body.innerText || '') : '';
  return t.indexOf('资源访问控制系统') >= 0 || hasNav || txt.indexOf('资源访问控制系统') >= 0;
})();
"""

// 仅做二验页桌面布局的视觉居中适配（不读取或修改任何表单值/认证逻辑）
private const val MFA_CENTER_JS = """
(function(){
  function centerTrustModal() {
    var btn = document.querySelector('.trust-device-sub-btn, .trust-device-cancel-btn, .trust-device-button');
    if (!btn) return;
    var el = btn;
    var dialog = null;
    while (el && el !== document.body && el !== document.documentElement) {
      var cs = window.getComputedStyle(el);
      var bg = cs.backgroundColor || '';
      var r = el.getBoundingClientRect();
      var isWhite = (bg === 'rgb(255, 255, 255)' || bg === 'rgba(255, 255, 255, 1)');
      var isBox = isWhite || parseFloat(cs.borderTopLeftRadius || '0') >= 6;
      if (isBox && r.width >= 180 && r.width <= 600 && r.height >= 100 && r.height < window.innerHeight * 0.9) {
        dialog = el;
      }
      el = el.parentElement;
    }
    if (dialog && !dialog.classList.contains('zjnu-go-trust-dialog')) {
      dialog.classList.add('zjnu-go-trust-dialog');
    }
  }

  var existing = document.getElementById('zjnu-go-mfa-style');
  if (!existing) {
    var meta = document.querySelector('meta[name="viewport"]');
    if (!meta) {
      meta = document.createElement('meta');
      meta.name = 'viewport';
      document.head.appendChild(meta);
    }
    meta.content = 'width=device-width, initial-scale=1.0, maximum-scale=2.0, user-scalable=yes';

    var style = document.createElement('style');
    style.id = 'zjnu-go-mfa-style';
    style.textContent = [
      'html, body { width: 100% !important; min-width: 0 !important; max-width: 100% !important; height: auto !important; min-height: 100vh !important; overflow-x: hidden !important; overflow-y: auto !important; margin: 0 !important; background: #EEF2F6 !important; }',
      'body * { max-width: 100vw !important; box-sizing: border-box !important; }',
      '.zjnu-go-mfa-card { position: relative !important; left: auto !important; right: auto !important; top: auto !important; bottom: auto !important; float: none !important; transform: none !important; width: calc(100% - 24px) !important; max-width: 440px !important; height: auto !important; min-height: 0 !important; overflow: visible !important; margin: 16px auto 28px auto !important; border-radius: 16px !important; background: #FFFFFF !important; box-shadow: 0 6px 28px rgba(15, 23, 42, 0.08) !important; }',
      '.zjnu-go-mfa-wrap { width: 100% !important; min-width: 0 !important; max-width: 100% !important; height: auto !important; min-height: 0 !important; overflow: visible !important; padding: 0 !important; margin: 0 auto !important; display: flex !important; flex-direction: column !important; align-items: center !important; justify-content: flex-start !important; left: auto !important; right: auto !important; transform: none !important; float: none !important; }',
      '.zjnu-go-trust-dialog { position: fixed !important; left: 50% !important; top: 50% !important; right: auto !important; bottom: auto !important; transform: translate(-50%, -50%) !important; width: calc(100vw - 32px) !important; max-width: 380px !important; max-height: 85vh !important; height: auto !important; overflow-y: auto !important; margin: 0 !important; padding: 20px !important; z-index: 2147483647 !important; background: #FFFFFF !important; border-radius: 16px !important; box-shadow: 0 16px 48px rgba(15, 23, 42, 0.28) !important; }',
      '.reauth-tab-item, .reauth-tab-more-btn { font-size: 13px !important; padding-left: 6px !important; padding-right: 6px !important; white-space: nowrap !important; overflow: visible !important; text-overflow: clip !important; flex: 0 0 auto !important; }',
      '.zjnu-go-hide-decor { display: none !important; }'
    ].join('\n');
    document.head.appendChild(style);

    var anchor = document.querySelector('.reauth-tab-item')
      || document.getElementById('casLoginForm')
      || document.getElementById('dynamicCode')
      || document.getElementById('idReAuthDesc');
    if (anchor) {
      var card = anchor;
      var el = anchor;
      while (el && el !== document.body && el !== document.documentElement) {
        var rect = el.getBoundingClientRect();
        var cs = window.getComputedStyle(el);
        var bg = cs.backgroundColor || '';
        var hasCardLook = (bg !== '' && bg !== 'rgba(0, 0, 0, 0)' && bg !== 'transparent')
          || parseFloat(cs.borderTopLeftRadius || '0') >= 6
          || (cs.backdropFilter && cs.backdropFilter !== 'none');
        if (hasCardLook && rect.width >= 260 && rect.width <= 760) {
          card = el;
        }
        el = el.parentElement;
      }
      card.classList.add('zjnu-go-mfa-card');
      var p = card.parentElement;
      while (p && p !== document.body && p !== document.documentElement) {
        p.classList.add('zjnu-go-mfa-wrap');
        for (var i = 0; i < p.children.length; i++) {
          var sib = p.children[i];
          if (sib !== card && !sib.contains(card)) {
            var hasInteractive = !!sib.querySelector('input, button, select, textarea, a, .reauth-tab-item, .trust-device-button');
            var hasText = (sib.innerText || '').trim().length > 20;
            if (!hasInteractive && !hasText) {
              sib.classList.add('zjnu-go-hide-decor');
            }
          }
        }
        p = p.parentElement;
      }
    }

    if (window.MutationObserver && document.body) {
      var obs = new MutationObserver(function() { centerTrustModal(); });
      obs.observe(document.body, { childList: true, subtree: true, attributes: true, attributeFilter: ['style', 'class'] });
    }
  }
  centerTrustModal();
  window.scrollTo(0, 0);
})();
"""

/**
 * 仅用于用户在官方可见网页中手动完成滑块/图形验证码、完善个人信息或任意二次验证。
 * 不注入任何自动解题、自动点击或绕过逻辑；仅在用户成功进入门户后读取会话 Cookie。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebViewLoginDialog(
  onDismiss: () -> Unit,
  onCookiesCaptured: (rootCookies: String?, authCookies: String?, onFinished: (Boolean, String?) -> Unit) -> Unit,
) {
  val p = CampusTheme.palette
  var loadProgress by remember { mutableIntStateOf(0) }
  var isVerifying by remember { mutableStateOf(false) }
  // 默认手机版保证登录页与滑块易操作；进入二验页时自动切到桌面端避免移动模板白屏
  var useDesktopUa by remember { mutableStateOf(false) }
  var userForcedUa by remember { mutableStateOf<Boolean?>(null) }
  var mobileUa by remember { mutableStateOf<String?>(null) }
  var tipText by remember { mutableStateOf("完成验证进入门户后将自动返回") }
  var tipIsError by remember { mutableStateOf(false) }

  val webViewRef = remember { mutableStateOf<WebView?>(null) }
  val disposedRef = remember { AtomicBoolean(false) }
  val verifyingRef = remember { AtomicBoolean(false) }
  val autoSwitchedRef = remember { AtomicReference<String?>(null) }

  fun captureAndVerify(manualTrigger: Boolean) {
    if (disposedRef.get() || !verifyingRef.compareAndSet(false, true)) return
    isVerifying = true
    tipIsError = false
    tipText = "正在校验网页登录状态……"
    val cm = CookieManager.getInstance()
    cm.flush()
    val rootUrl = "${CampusConstants.WEBVPN_ORIGIN}/"
    val authUrl = WrdVpn.toWebVpnUrl("http://authserver.zjnu.edu.cn/authserver/")
    val rootCookies = cm.getCookie(rootUrl)
    val authCookies = cm.getCookie(authUrl)
    onCookiesCaptured(rootCookies, authCookies) { ok, errMsg ->
      if (disposedRef.get()) return@onCookiesCaptured
      isVerifying = false
      verifyingRef.set(false)
      if (!ok) {
        if (manualTrigger || !errMsg.isNullOrBlank()) {
          tipIsError = true
          tipText = errMsg ?: "尚未检测到有效门户登录态，请先完成验证并进入「资源访问控制系统」"
        } else {
          tipText = "完成验证进入门户后将自动返回"
        }
      }
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      disposedRef.set(true)
      webViewRef.value?.let { wv ->
        wv.stopLoading()
        wv.destroy()
      }
      webViewRef.value = null
    }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(
      usePlatformDefaultWidth = false,
      decorFitsSystemWindows = false,
    ),
  ) {
    BackHandler {
      val wv = webViewRef.value
      if (wv != null && wv.canGoBack()) {
        wv.goBack()
      } else {
        onDismiss()
      }
    }

    Column(
      modifier = Modifier
        .fillMaxSize()
        .background(p.bg)
        .statusBarsPadding()
        .navigationBarsPadding()
        .imePadding(),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(p.surface)
          .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(onClick = onDismiss) {
          Icon(Icons.Default.Close, contentDescription = "关闭", tint = p.ink)
        }
        Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
          Text(
            text = "网页验证登录",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = p.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = CampusConstants.WEBVPN_HOST,
            style = MaterialTheme.typography.labelSmall,
            color = p.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        TextButton(
          onClick = {
            val next = !useDesktopUa
            useDesktopUa = next
            userForcedUa = next
            tipIsError = false
            tipText = if (next) "已切换为桌面版" else "已切换为手机版"
            webViewRef.value?.let { wv ->
              wv.settings.userAgentString = if (next) CampusConstants.AUTH_USER_AGENT else (mobileUa ?: CampusConstants.USER_AGENT)
              wv.reload()
            }
          },
        ) {
          Text(
            text = if (useDesktopUa) "手机版" else "桌面版",
            style = MaterialTheme.typography.labelMedium,
            color = p.muted,
          )
        }
        IconButton(
          onClick = {
            tipIsError = false
            webViewRef.value?.reload()
          },
        ) {
          Icon(Icons.Default.Refresh, contentDescription = "刷新", tint = p.ink, modifier = Modifier.size(20.dp))
        }
        TextButton(
          enabled = !isVerifying,
          onClick = { captureAndVerify(manualTrigger = true) },
        ) {
          Text(
            text = if (isVerifying) "校验中" else "已完成",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (isVerifying) p.muted else p.accentInk,
          )
        }
      }

      if (loadProgress in 1..99) {
        LinearProgressIndicator(
          progress = { loadProgress / 100f },
          modifier = Modifier.fillMaxWidth().height(2.dp),
          color = p.accent,
          trackColor = p.hairline,
        )
      } else {
        HorizontalDivider(thickness = 0.5.dp, color = p.hairline)
      }

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(if (tipIsError) p.dangerSoft else p.surface2)
          .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = tipText,
          style = MaterialTheme.typography.labelSmall,
          color = if (tipIsError) p.danger else p.muted,
        )
      }

      AndroidView(
        modifier = Modifier.fillMaxWidth().weight(1f),
        factory = { ctx ->
          WebView(ctx).apply {
            webViewRef.value = this
            mobileUa = settings.userAgentString
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            settings.setSupportMultipleWindows(false)

            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            cm.setAcceptThirdPartyCookies(this, false)

            webChromeClient = object : WebChromeClient() {
              override fun onProgressChanged(view: WebView?, newProgress: Int) {
                loadProgress = newProgress
              }

              override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                if (consoleMessage?.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                  val raw = consoleMessage.message().orEmpty().trim()
                  if (raw.isNotEmpty() && !verifyingRef.get() && !tipIsError) {
                    tipText = "页面脚本异常（可点右上角切换手机/桌面版或刷新）: ${Redactor.redactText(raw).take(60)}"
                    tipIsError = true
                  }
                }
                return super.onConsoleMessage(consoleMessage)
              }
            }

            webViewClient = object : WebViewClient() {
              override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                if (request?.isForMainFrame == false) return false
                val uri = request?.url ?: return false
                val scheme = uri.scheme?.lowercase().orEmpty()
                if (scheme != "http" && scheme != "https") return true
                val host = uri.host?.lowercase().orEmpty()
                return !(host == "zjnu.edu.cn" || host.endsWith(".zjnu.edu.cn"))
              }

              override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                super.onPageStarted(view, url, favicon)
                val current = view ?: return
                val u = url ?: return
                val low = u.lowercase()
                // 仅在进入二验页时单向自动切到桌面端 UA，避免干扰登录/回调 302 跳转
                if (
                  userForcedUa == null &&
                  !useDesktopUa &&
                  ("/reauthcheck/" in low || "reauthloginview" in low) &&
                  autoSwitchedRef.compareAndSet(null, u)
                ) {
                  useDesktopUa = true
                  current.settings.userAgentString = CampusConstants.AUTH_USER_AGENT
                  current.stopLoading()
                  current.post {
                    if (!disposedRef.get()) {
                      current.loadUrl(u)
                    }
                  }
                }
              }

              override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?,
              ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true && !verifyingRef.get()) {
                  val desc = error?.description?.toString().orEmpty().ifBlank { "网络加载失败" }
                  tipIsError = true
                  tipText = "页面加载出错: ${Redactor.redactText(desc).take(60)}"
                }
              }

              override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                val current = view ?: return
                val u = url ?: return
                val low = u.lowercase()
                if (useDesktopUa && ("/reauthcheck/" in low || "reauthloginview" in low) && !disposedRef.get()) {
                  current.evaluateJavascript(MFA_CENTER_JS, null)
                  current.postDelayed(
                    {
                      if (!disposedRef.get()) {
                        current.evaluateJavascript("window.scrollTo(0,0);", null)
                      }
                    },
                    180L,
                  )
                }
                val parsed = u.toHttpUrlOrNull() ?: return
                val isPortalPath = parsed.host.equals(CampusConstants.WEBVPN_HOST, ignoreCase = true) &&
                  (parsed.encodedPath == "/" || parsed.encodedPath.isEmpty())
                if (!isPortalPath || disposedRef.get() || verifyingRef.get()) return
                current.postDelayed(
                  {
                    if (disposedRef.get() || verifyingRef.get()) return@postDelayed
                    current.evaluateJavascript(PORTAL_CHECK_JS) { rawResult ->
                      if (rawResult?.trim() == "true" && !disposedRef.get()) {
                        captureAndVerify(manualTrigger = false)
                      }
                    }
                  },
                  500L,
                )
              }
            }

            // 清理 WebView 旧 Cookie 后加载学校官方 WebVPN 入口，避免残留半登录态干扰
            cm.removeAllCookies {
              cm.flush()
              post {
                if (!disposedRef.get()) {
                  loadUrl("${CampusConstants.WEBVPN_ORIGIN}/")
                }
              }
            }
          }
        },
      )
    }
  }
}
