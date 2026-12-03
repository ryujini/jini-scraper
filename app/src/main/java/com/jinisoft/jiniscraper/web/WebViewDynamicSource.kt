package com.jinisoft.jiniscraper.web

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.Build
import android.os.SystemClock
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.jinisoft.jiniscraper.core.DynamicPageParser
import com.jinisoft.jiniscraper.core.PageContent
import com.jinisoft.jiniscraper.core.ScrapeException
import com.jinisoft.jiniscraper.core.SearchWaitSpec
import com.jinisoft.jiniscraper.data.ExternalNetwork
import com.jinisoft.jiniscraper.net.OkHttpStaticSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.json.JSONTokener
import kotlin.coroutines.resume

/**
 * 동적 엔진: 화면에 붙은 WebView 로 페이지를 실제로 렌더링한 뒤 DOM 의 링크를 읽습니다.
 *
 * 같은 WebView 를 사용자가 보는 '수동 확인' 화면에도 그대로 쓰기 때문에,
 * 구글 봇 확인을 한 번 통과하면 그 쿠키로 이어서 스크랩이 됩니다.
 *
 * 구글·네이버 검색은 처음 화면이 자바스크립트 확인/동의/리다이렉트 페이지이고,
 * 실제 결과는 몇 초 뒤에 그려집니다. 그래서 검색 결과 페이지에서는 링크가 충분히
 * 모이고 화면이 안정될 때까지 기다렸다가 읽습니다(0건 버그 수정).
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
        if (!ExternalNetwork.isAllowed()) return
        withMain { webView?.loadUrl(url) }
    }

    /** 사용자가 확인을 마쳤는지와 무관하게, 현재 WebView 쿠키로 다시 받습니다. */
    suspend fun fetch(url: String, timeoutMs: Long = 45_000L): PageContent = withContext(Dispatchers.Main) {
        if (!ExternalNetwork.isAllowed()) throw ScrapeException(ExternalNetwork.BLOCKED_MESSAGE)
        val view = webView ?: throw ScrapeException(
            "동적(WebView) 처리를 이 기기에서 쓸수 없습니다. 정적 처리로 바꿔 보세요.",
        )

        var attempt = 0
        var page: PageContent? = null
        while (page == null) {
            loadAndWait(view, url, timeoutMs)
            delay(SETTLE_DELAY_MS)

            var snapshot = readProbe(view)
            if (snapshot != null && snapshot.isSearchPage && !snapshot.blocked && !snapshot.noResults) {
                // 구글 JS 챌린지·동의·리다이렉트 뒤 실제 결과가 그려질 때까지 기다립니다.
                waitForResults(view)
                snapshot = readProbe(view)
            }

            val raw = evaluate(view, COLLECT_SCRIPT)
            val parsed = DynamicPageParser.parse(unquote(raw))
            val links = parsed.links.orEmpty()
            val blocked = snapshot?.blocked == true
            val noResults = snapshot?.noResults == true
            // 상단 메뉴/로그인 링크를 빼고, 실제 본문 결과 링크가 충분한지로 봅니다.
            val resultLinks = SearchWaitSpec.countResultLinks(links, parsed.finalUrl)
            val stillEmptySearch = SearchWaitSpec.isSearchResultsPage(parsed.finalUrl) &&
                resultLinks < SearchWaitSpec.MIN_RENDERED_RESULTS && !blocked && !noResults

            // 한 번 더: 쿠키가 막 자리 잡은 경우가 있어 새로 열어 한 번만 재시도합니다.
            if (attempt == 0 && stillEmptySearch) {
                attempt++
                delay(RETRY_DELAY_MS)
                continue
            }

            if (parsed.finalUrl.isBlank() && links.isEmpty()) {
                throw ScrapeException("동적 페이지에서 내용을 읽지 못했습니다.")
            }
            page = parsed.copy(statusCode = mainFrameStatus)
        }
        return@withContext page!!
    }

    fun stopLoading() {
        withMain { webView?.stopLoading() }
    }

    /** 외부 인터넷을 끄면 뒤에 깔린 웹뷰도 빈 화면으로 돌려 더 이상 요청하지 않게 합니다. */
    fun clear() {
        withMain {
            webView?.stopLoading()
            webView?.loadUrl("about:blank")
        }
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

    /**
     * 검색 결과 화면이 다 그려질 때까지 살펴봅니다.
     *
     * 상단 메뉴·로그인·푸터가 아닌 '본문 결과 링크 수'([Probe.results])가 충분해지고 화면이
     * 안정될 때까지 기다리며, 결과가 적으면 아래로 스크롤해 지연 로딩되는 결과까지 불러옵니다.
     */
    private suspend fun waitForResults(view: WebView) {
        val deadline = SystemClock.uptimeMillis() + SEARCH_WAIT_MS
        var stable = 0
        var lastUrl = ""
        var lastResults = -1
        var lastScrollAt = 0L
        while (SystemClock.uptimeMillis() < deadline) {
            delay(POLL_MS)
            val probe = readProbe(view) ?: continue
            if (probe.blocked || probe.noResults) return

            val ready = SearchWaitSpec.isResultsReady(
                resultLinks = probe.results,
                documentComplete = probe.complete,
                noResults = probe.noResults,
                blocked = probe.blocked,
            )
            // 결과가 적어도 끝까지 내렸고 화면이 안정됐으면 더 기다리지 않습니다.
            val settled = ready ||
                (probe.complete && probe.atBottom && probe.results >= SearchWaitSpec.MIN_RENDERED_RESULTS)
            if (settled && probe.url == lastUrl && probe.results == lastResults) {
                stable++
            } else {
                stable = 0
            }
            if (settled && stable >= SearchWaitSpec.STABLE_POLLS - 1) return

            lastUrl = probe.url
            lastResults = probe.results

            // 본문 결과가 아직 적으면 아래로 내려 지연 로딩을 깨웁니다.
            val now = SystemClock.uptimeMillis()
            if (!ready && now - lastScrollAt > SCROLL_INTERVAL_MS) {
                lastScrollAt = now
                evaluateQuiet(view, SCROLL_SCRIPT)
            }
        }
    }

    /** 현재 화면의 링크 수·주소·차단 여부를 읽습니다. */
    private suspend fun readProbe(view: WebView): Probe? {
        val raw = evaluate(view, PROBE_SCRIPT)
        val json = runCatching { JSONObject(unquote(raw)) }.getOrNull() ?: return null
        val url = json.optString("url")
        val text = json.optString("text").take(3000)
        return Probe(
            url = url,
            anchors = json.optInt("anchors", 0),
            results = json.optInt("results", 0),
            complete = json.optBoolean("complete", false),
            atBottom = json.optBoolean("atBottom", false),
            blocked = SearchWaitSpec.isChallenge(url, text),
            noResults = SearchWaitSpec.saysNoResults(text),
        )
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

    private suspend fun evaluateQuiet(view: WebView, script: String) {
        runCatching { evaluate(view, script) }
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

    private data class Probe(
        val url: String,
        val anchors: Int,
        val results: Int,
        val complete: Boolean,
        val atBottom: Boolean,
        val blocked: Boolean,
        val noResults: Boolean,
    ) {
        val isSearchPage: Boolean get() = SearchWaitSpec.isSearchResultsPage(url)
    }

    companion object {
        private const val SETTLE_DELAY_MS = 900L
        private const val POLL_MS = 350L
        private const val SEARCH_WAIT_MS = 25_000L
        private const val RETRY_DELAY_MS = 1_200L
        private const val SCROLL_INTERVAL_MS = 900L

        /** 화면의 링크 수·본문 결과 수·준비 상태를 가볍게 확인하는 스크립트. */
        val PROBE_SCRIPT: String = """
            (function () {
              try {
                function navHost(h) {
                  var list = ['accounts.google.com','policies.google.com','support.google.com',
                    'myaccount.google.com','gstatic.com','googleusercontent.com','googleadservices.com',
                    'googlesyndication.com','doubleclick.net','recaptcha.net','clients6.google.com','apis.google.com'];
                  for (var i = 0; i < list.length; i++) {
                    if (h === list[i] || h.slice(-(list[i].length + 1)) === '.' + list[i]) return true;
                  }
                  return false;
                }
                function googleHost(h) {
                  return h === 'google.com' || /(^|\.)google\.[a-z.]{2,}$/.test(h);
                }
                function useful(h, p) {
                  var hosts = ['maps.google.','play.google.','news.google.','translate.google.',
                    'finance.google.','shopping.google.','books.google.','trends.google.',
                    'scholar.google.','flights.google.','earth.google.','photos.google.',
                    'sites.google.','docs.google.','drive.google.','groups.google.'];
                  for (var i = 0; i < hosts.length; i++) { if (h.indexOf(hosts[i]) === 0) return true; }
                  var paths = ['/maps','/finance','/travel','/flights','/shopping','/books',
                    '/trends','/translate','/amp/s/'];
                  for (var j = 0; j < paths.length; j++) {
                    if (p === paths[j] || p.indexOf(paths[j] + '/') === 0 || p.indexOf(paths[j] + '?') === 0) return true;
                  }
                  return false;
                }
                var isGoogleSerp = /^https?:\/\/([a-z0-9-]+\.)*google\.[a-z.]{2,}\//.test(location.href);
                var a = document.querySelectorAll('a[href]');
                var anchors = 0, results = 0, seen = {};
                for (var i = 0; i < a.length; i++) {
                  var raw = a[i].getAttribute('href') || '';
                  if (!raw || raw.indexOf('javascript:') === 0 || raw.indexOf('#') === 0) continue;
                  anchors++;
                  var u;
                  try { u = new URL(raw, document.baseURI); } catch (e) { continue; }
                  if (u.protocol !== 'http:' && u.protocol !== 'https:') continue;
                  var h = u.hostname.toLowerCase();
                  if (!h || navHost(h)) continue;
                  if (isGoogleSerp && googleHost(h) && !useful(h, u.pathname.toLowerCase())) continue;
                  if (seen[u.href]) continue;
                  seen[u.href] = 1;
                  results++;
                }
                var t = (document.body && document.body.innerText) ? document.body.innerText : '';
                var atBottom = (window.innerHeight + window.scrollY) >= (document.body.scrollHeight - 8);
                return JSON.stringify({
                  url: location.href,
                  anchors: anchors,
                  results: results,
                  complete: document.readyState === 'complete',
                  atBottom: atBottom,
                  text: t.slice(0, 3000)
                });
              } catch (e) {
                return JSON.stringify({ url: location.href, anchors: 0, results: 0, complete: true, atBottom: true, text: '' });
              }
            })()
        """.trimIndent()

        val SCROLL_SCRIPT: String = """
            (function () {
              try {
                var step = Math.max(300, window.innerHeight * 0.8);
                window.scrollTo(0, Math.min(document.body.scrollHeight, window.scrollY + step));
                return 'ok';
              } catch (e) { return 'ok'; }
            })()
        """.trimIndent()

        /** DOM 의 링크·텍스트를 JSON 으로 모으는 스크립트. */
        val COLLECT_SCRIPT: String = """
            (function () {
              try {
                var out = [], seen = {}, limit = 4000;
                function abs(u) { try { return new URL(u, document.baseURI).href; } catch (e) { return ''; } }
                function push(u, t, d, m, i, e) {
                  u = abs(u || '');
                  if (!u || !/^https?:/i.test(u)) return;
                  if (seen[u]) return;
                  seen[u] = 1;
                  out.push({ u: u, t: (t || '').replace(/\s+/g, ' ').trim().slice(0, 300), d: !!d, m: !!m, i: !!i, e: !!e });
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
                var media = document.querySelectorAll('video[src],video source[src],iframe[src],embed[src]');
                for (var j = 0; j < media.length && out.length < limit; j++) {
                  var m = media[j];
                  var tag = (m.tagName || '').toLowerCase();
                  var framed = (tag === 'iframe' || tag === 'embed');
                  push(m.getAttribute('src'), m.getAttribute('title') || '', false, true, false, framed);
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
