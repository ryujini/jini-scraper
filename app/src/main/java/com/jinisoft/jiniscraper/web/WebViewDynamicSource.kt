package com.jinisoft.jiniscraper.web

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.Build
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.jinisoft.jiniscraper.core.DynamicPageParser
import com.jinisoft.jiniscraper.core.PageContent
import com.jinisoft.jiniscraper.core.ScrapeException
import com.jinisoft.jiniscraper.net.OkHttpStaticSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONTokener
import kotlin.coroutines.resume

/**
 * 동적 엔진: 화면에 붙은 WebView 로 페이지를 실제로 렌더링한 뒤 DOM 의 링크를 읽습니다.
 *
 * 같은 WebView 를 사용자가 보는 '수동 확인' 화면에도 그대로 쓰기 때문에,
 * 구글 봇 확인을 한 번 통과하면 그 쿠키로 이어서 스크랩이 됩니다.
 */
class WebViewDynamicSource(private val context: Context) {

    private var webView: WebView? = null
    private var mainFrameStatus: Int = 200
    private var interactive = false

    val available: Boolean get() = webView != null

    /** Compose 의 AndroidView 가 만든 WebView 를 연결합니다(메인 스레드). */
    fun attach(view: WebView) {
        if (webView === view) return
        webView = view
        configure(view)
        applyTouchPolicy(view)
    }

    /** 사람 확인 화면일 때만 손가락 입력을 받습니다(뒤에 깔린 웹뷰가 실수로 눌리지 않게). */
    fun setInteractive(value: Boolean) {
        interactive = value
        webView?.let { applyTouchPolicy(it) }
    }

    private fun applyTouchPolicy(view: WebView) {
        view.setOnTouchListener { _, _ -> !interactive }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun configure(view: WebView) {
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = true
            displayZoomControls = false
            mediaPlaybackRequiresUserGesture = true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            }
            userAgentString = OkHttpStaticSource.USER_AGENT
            cacheMode = WebSettings.LOAD_DEFAULT
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, true)
        view.setBackgroundColor(Color.parseColor("#0A1119"))
        view.isVerticalScrollBarEnabled = true
        view.isHorizontalScrollBarEnabled = false
        view.webViewClient = WebViewClient()
    }

    /** 사용자가 직접 보고 통과할 수 있도록 화면에 띄웁니다. */
    fun loadForUser(url: String) {
        withMain { webView?.loadUrl(url) }
    }

    /** 사용자가 확인을 마쳤는지와 무관하게, 현재 WebView 쿠키로 다시 받습니다. */
    suspend fun fetch(url: String, timeoutMs: Long = 40_000L): PageContent = withContext(Dispatchers.Main) {
        val view = webView ?: throw ScrapeException(
            "동적(WebView) 처리를 이 기기에서 쓸수 없습니다. 정적 처리로 바꿔 보세요.",
        )
        loadAndWait(view, url, timeoutMs)
        delay(SETTLE_DELAY_MS)
        val raw = evaluate(view, COLLECT_SCRIPT)
        val json = unquote(raw)
        val parsed = DynamicPageParser.parse(json)
        if (parsed.finalUrl.isBlank() && parsed.links.isNullOrEmpty()) {
            throw ScrapeException("동적 페이지에서 내용을 읽지 못했습니다.")
        }
        parsed.copy(statusCode = mainFrameStatus)
    }

    fun stopLoading() {
        withMain { webView?.stopLoading() }
    }

    private suspend fun loadAndWait(view: WebView, url: String, timeoutMs: Long) {
        val gate = CompletableDeferred<Unit>()
        mainFrameStatus = 200
        view.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String?) {
                if (!gate.isCompleted) gate.complete(Unit)
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest?,
                error: WebResourceError?,
            ) {
                if (request?.isForMainFrame == true) {
                    if (error?.errorCode == ERROR_HOST_LOOKUP || error?.errorCode == ERROR_CONNECT) {
                        mainFrameStatus = 0
                    }
                    if (!gate.isCompleted) gate.complete(Unit)
                }
            }

            override fun onReceivedHttpError(
                view: WebView,
                request: WebResourceRequest?,
                errorResponse: android.webkit.WebResourceResponse?,
            ) {
                if (request?.isForMainFrame == true) {
                    mainFrameStatus = errorResponse?.statusCode ?: mainFrameStatus
                    if (!gate.isCompleted) gate.complete(Unit)
                }
            }
        }
        view.loadUrl(url)
        val finished = withTimeoutOrNull(timeoutMs) { gate.await() }
        if (finished == null) {
            view.stopLoading()
        }
    }

    private suspend fun evaluate(view: WebView, script: String): String =
        suspendCancellableCoroutine { continuation ->
            runCatching {
                view.evaluateJavascript(script) { value ->
                    if (continuation.isActive) continuation.resume(value ?: "")
                }
            }.onFailure {
                if (continuation.isActive) continuation.resume("")
            }
        }

    /** evaluateJavascript 는 자바스크립트 문자열을 JSON 문자열로 감싸 돌려줍니다. */
    private fun unquote(value: String): String {
        if (value.isBlank() || value == "null") return ""
        val parsed = runCatching { JSONTokener(value).nextValue() }.getOrNull()
        return when (parsed) {
            is String -> parsed
            null -> value
            else -> value
        }
    }

    private fun withMain(block: () -> Unit) {
        android.os.Handler(context.mainLooper).post(block)
    }

    companion object {
        private const val SETTLE_DELAY_MS = 900L

        /** DOM 의 링크·텍스트를 JSON 으로 모으는 스크립트. */
        val COLLECT_SCRIPT: String = """
            (function () {
              try {
                var out = [], seen = {}, limit = 4000;
                function abs(u) { try { return new URL(u, document.baseURI).href; } catch (e) { return ''; } }
                function push(u, t, d, m, i) {
                  u = abs(u || '');
                  if (!u || !/^https?:/i.test(u)) return;
                  if (seen[u]) return;
                  seen[u] = 1;
                  out.push({ u: u, t: (t || '').replace(/\s+/g, ' ').trim().slice(0, 300), d: !!d, m: !!m, i: !!i });
                }
                var els = document.querySelectorAll('a[href],area[href],[data-href],[data-url],[data-download-url],[data-file],[data-link]');
                for (var i = 0; i < els.length && out.length < limit; i++) {
                  var el = els[i];
                  var href = el.getAttribute('href') || el.getAttribute('data-href') ||
                             el.getAttribute('data-url') || el.getAttribute('data-download-url') ||
                             el.getAttribute('data-file') || el.getAttribute('data-link');
                  var text = el.innerText || el.textContent ||
                             el.getAttribute('title') || el.getAttribute('aria-label') || '';
                  var dl = el.hasAttribute('download') || el.hasAttribute('data-download-url');
                  push(href, text, dl);
                }
                var media = document.querySelectorAll('video[src],video source[src],audio source[src],iframe[src],embed[src],track[src]');
                for (var j = 0; j < media.length && out.length < limit; j++) {
                  var m = media[j];
                  push(m.getAttribute('src'), m.getAttribute('title') || '', false, true, false);
                }
                var imgs = document.querySelectorAll('img');
                for (var k = 0; k < imgs.length && out.length < limit; k++) {
                  var im = imgs[k];
                  var w = parseInt(im.getAttribute('width') || '0', 10) || 0;
                  var hgt = parseInt(im.getAttribute('height') || '0', 10) || 0;
                  if ((w > 0 && w <= 2) || (hgt > 0 && hgt <= 2)) continue;
                  var src = im.getAttribute('src') || im.getAttribute('data-src') ||
                            im.getAttribute('data-original') || im.getAttribute('data-lazy-src') || '';
                  var alt = im.getAttribute('alt') || im.getAttribute('title') || '';
                  push(src, alt, false, false, true);
                  var set = im.getAttribute('srcset') || im.getAttribute('data-srcset') || '';
                  if (set) {
                    var best = '', bestWeight = -1;
                    var parts = set.split(',');
                    for (var p = 0; p < parts.length; p++) {
                      var bits = parts[p].trim().split(/\s+/);
                      var cand = bits[0] || '';
                      var weight = parseFloat((bits[1] || '0').replace(/[wx]/, '')) || 0;
                      if (cand && weight >= bestWeight) { best = cand; bestWeight = weight; }
                    }
                    if (best && best !== src) push(best, alt, false, false, true);
                  }
                }
                var body = (document.body && document.body.innerText) ? document.body.innerText : '';
                return JSON.stringify({
                  url: location.href,
                  title: document.title || '',
                  text: body.slice(0, 4000),
                  links: out
                });
              } catch (e) {
                return JSON.stringify({ url: location.href, title: document.title || '', text: '', links: [] });
              }
            })()
        """.trimIndent()
    }
}
