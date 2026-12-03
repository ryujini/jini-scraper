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
import com.jinisoft.jiniscraper.core.FetchProgress
import com.jinisoft.jiniscraper.core.FetchStage
import com.jinisoft.jiniscraper.core.MoreAction
import com.jinisoft.jiniscraper.core.MoreButtonPolicy
import com.jinisoft.jiniscraper.core.PageContent
import com.jinisoft.jiniscraper.core.PageHeuristics
import com.jinisoft.jiniscraper.core.PageSample
import com.jinisoft.jiniscraper.core.PageStability
import com.jinisoft.jiniscraper.core.RawLink
import com.jinisoft.jiniscraper.core.ScrapeException
import com.jinisoft.jiniscraper.core.ScrapeLimits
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
 * 동적 엔진: 화면에 붙은 WebView 로 페이지를 실제로 렌더링한 뒤 DOM 을 읽습니다.
 *
 * 같은 WebView 를 사용자가 보는 '수동 확인' 화면에도 그대로 쓰기 때문에,
 * 구글 봇 확인을 한 번 통과하면 그 쿠키로 이어서 스크랩이 됩니다.
 *
 * 예전에는 `onPageFinished` 가 오면 0.9초만 기다리고 바로 읽어서,
 * - 자바스크립트로 나중에 그려지는 검색 결과(0건 버그),
 * - 스크롤해야 불러오는 지연 로딩 사진·목록,
 * - '더보기' 뒤에 붙는 결과
 * 를 놓쳤습니다. 지금은 문서 상태·DOM 크기·글자 수·남은 사진·링크 수를 함께 보며
 * 화면이 안정될 때까지 기다리고, 일반 페이지도 스크롤해 지연 로딩을 깨웁니다.
 */
class WebViewDynamicSource(private val context: Context) {

    private var webView: WebView? = null
    private var mainFrameStatus: Int = 200
    private var interactive = false

    /** 로딩 중 구글 sorry·동의 화면으로 넘어갔을 때 그 주소(기다리지 않고 바로 알리기 위함). */
    private var earlyChallengeUrl: String? = null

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

    /**
     * 사용자가 확인을 마침과 무관하게, 현재 WebView 쿠키로 다시 받습니다.
     *
     * [targetLinks] 가 0 보다 크면 그만큼 찾았을 때 검색 '더보기'를 그만둡니다.
     * [onProgress] 로 지금 단계와 찾은 링크 수를 실시간으로 알립니다.
     */
    suspend fun fetch(
        url: String,
        timeoutMs: Long = ScrapeLimits.MAX_LOAD_WAIT_MS,
        targetLinks: Int = 0,
        onProgress: ((FetchProgress) -> Unit)? = null,
        referer: String? = null,
    ): PageContent = withContext(Dispatchers.Main) {
        if (!ExternalNetwork.isAllowed()) throw ScrapeException(ExternalNetwork.BLOCKED_MESSAGE)
        val view = webView ?: throw ScrapeException(
            "동적(WebView) 처리를 이 기기에서 쓸수 없습니다. 정적 처리로 바꿔 보세요.",
        )

        var attempt = 0
        var page: PageContent? = null
        while (page == null) {
            onProgress?.invoke(FetchProgress(FetchStage.LOADING))
            loadAndWait(view, url, timeoutMs, referer)
            // 구글 /sorry/·동의 화면은 정해진 시간을 다 기다리지 않고 바로 사람 확인으로 넘깁니다.
            earlyChallengeUrl?.let { blockedUrl ->
                return@withContext PageContent(finalUrl = blockedUrl, textSample = "", statusCode = 200)
            }
            delay(SETTLE_DELAY_MS)

            var probe = readProbe(view)
            val searchPage = probe?.isSearchPage == true ||
                SearchWaitSpec.isSearchResultsPage(probe?.url ?: url)
            val published = if (searchPage) {
                // 검색 결과: 실제 결과가 그려질 때까지 기다리고, 더보기·다음으로 결과를 늘립니다.
                waitForResults(view, onProgress = onProgress)
                val accumulated = LinkedHashMap<String, RawLink>()
                var meta = collectPage(view, accumulated)
                expandSearchResults(view, accumulated, targetLinks, onProgress)
                meta = collectPage(view, accumulated)
                onProgress?.invoke(FetchProgress(FetchStage.RENDERING, accumulated.size))
                meta.copy(statusCode = mainFrameStatus)
            } else {
                // 일반 페이지: 문서·DOM·사진·지연 로딩 콘텐츠가 안정될 때까지 기다립니다.
                stabilizePage(view, ScrapeLimits.MAX_PAGE_WAIT_MS, onProgress)
                collectPage(view, null).copy(statusCode = mainFrameStatus)
            }

            probe = readProbe(view)
            val links = published.linksOrParse()
            val blocked = probe?.blocked == true || SearchWaitSpec.isChallenge(
                published.finalUrl.ifBlank { url },
                published.textSample,
            )
            val noResults = probe?.noResults == true
            val resultLinks = SearchWaitSpec.countResultLinks(links, published.finalUrl.ifBlank { url })
            val stillEmptySearch = searchPage && !blocked && !noResults &&
                resultLinks < SearchWaitSpec.MIN_RENDERED_RESULTS

            // 한 번 더: 쿠키가 막 자리 잡았거나 로딩이 실패한 경우 새로 열어 한 번만 재시도합니다.
            val loadFailed = mainFrameStatus == 0
            if (attempt == 0 && (stillEmptySearch || loadFailed) && !blocked) {
                attempt++
                delay(RETRY_DELAY_MS)
                continue
            }

            if (published.finalUrl.isBlank() && links.isEmpty()) {
                throw ScrapeException("동적 페이지에서 내용을 읽지 못했습니다.")
            }
            page = published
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

    private suspend fun loadAndWait(
        view: WebView,
        url: String,
        timeoutMs: Long,
        referer: String? = null,
    ) {
        val gate = CompletableDeferred<Unit>()
        mainFrameStatus = 200
        earlyChallengeUrl = null
        view.webViewClient = object : WebViewClient() {
            /** 로딩 중 주소가 구글 sorry·동의 화면으로 바뀌면 기다리지 않고 바로 알립니다. */
            private fun watchChallenge(target: String?) {
                val value = target ?: return
                if (earlyChallengeUrl != null) return
                if (!PageHeuristics.isChallengeUrl(value)) return
                earlyChallengeUrl = value
                if (!gate.isCompleted) gate.complete(Unit)
                view.stopLoading()
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                watchChallenge(url)
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                watchChallenge(url)
            }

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
        if (referer.isNullOrBlank()) {
            view.loadUrl(url)
        } else {
            view.loadUrl(url, mapOf("Referer" to referer))
        }
        val finished = withTimeoutOrNull(timeoutMs) { gate.await() }
        if (finished == null) {
            view.stopLoading()
        }
    }

    // ------------------------------------------------------------------
    // 일반 페이지 안정화 — readyState·DOM·사진·지연 로딩 스크롤
    // ------------------------------------------------------------------

    private suspend fun stabilizePage(
        view: WebView,
        maxWaitMs: Long,
        onProgress: ((FetchProgress) -> Unit)? = null,
    ) {
        val deadline = SystemClock.uptimeMillis() + maxWaitMs
        var previous: PageSample? = null
        var same = 0
        var scrolls = 0
        var lastScrollAt = 0L
        var polls = 0
        while (SystemClock.uptimeMillis() < deadline) {
            delay(POLL_MS)
            val sample = readSample(view) ?: continue
            if (polls++ % PROGRESS_EVERY_POLLS == 0) {
                onProgress?.invoke(FetchProgress(FetchStage.SETTLING, sample.linkCount))
            }
            if (previous != null && sample.fingerprint == previous.fingerprint) same++ else same = 0
            if (PageStability.isStable(previous, sample, same)) return
            previous = sample

            val now = SystemClock.uptimeMillis()
            if (PageStability.shouldScroll(sample, scrolls) && now - lastScrollAt > SCROLL_INTERVAL_MS) {
                lastScrollAt = now
                scrolls++
                evaluateQuiet(view, SCROLL_SCRIPT)
            }
            // 바닥까지 내려왔는데 DOM·글자 수가 더 늘지 않으면 끝으로 봅니다.
            if (sample.atBottom && same >= ScrapeLimits.SCROLL_STALL_LIMIT) return
        }
    }

    /**
     * 검색 결과 화면에서 '더보기'·'다음'을 최대 [ScrapeLimits.MAX_SEARCH_MORE]번 누릅니다.
     *
     * 누를 때마다 반드시 [accumulated] 의 링크 수가 늘었는지 확인하고, 두 번 연속 늘지 않으면
     * 그만둡니다. 목표 건수([targetLinks])를 이미 채웠으면 더보기를 더 누르지 않습니다.
     */
    private suspend fun expandSearchResults(
        view: WebView,
        accumulated: MutableMap<String, RawLink>,
        targetLinks: Int = 0,
        onProgress: ((FetchProgress) -> Unit)? = null,
    ) {
        val deadline = SystemClock.uptimeMillis() + ScrapeLimits.MAX_SEARCH_WAIT_MS
        var actions = 0
        var stalled = 0
        while (actions < ScrapeLimits.MAX_SEARCH_MORE &&
            stalled < ScrapeLimits.SCROLL_STALL_LIMIT &&
            SystemClock.uptimeMillis() < deadline
        ) {
            if (targetLinks > 0 && accumulated.size >= targetLinks) return
            val probe = readProbe(view)
            if (probe?.blocked == true || probe?.noResults == true) return
            val before = accumulated.size

            val clicked = clickMore(view)
            if (clicked.isNotBlank()) {
                actions++
                onProgress?.invoke(
                    FetchProgress(
                        stage = FetchStage.EXPANDING,
                        foundLinks = before,
                        round = actions,
                        maxRounds = ScrapeLimits.MAX_SEARCH_MORE,
                    ),
                )
                delay(MORE_CLICK_DELAY_MS)
                waitForResults(view, ScrapeLimits.SEARCH_ACTION_WAIT_MS, null)
            } else {
                evaluateQuiet(view, SCROLL_SCRIPT)
                delay(SCROLL_INTERVAL_MS)
            }

            collectPage(view, accumulated)
            if (accumulated.size > before) {
                stalled = 0
                onProgress?.invoke(
                    FetchProgress(
                        stage = FetchStage.EXPANDING,
                        foundLinks = accumulated.size,
                        round = actions,
                        maxRounds = ScrapeLimits.MAX_SEARCH_MORE,
                    ),
                )
            } else {
                stalled++
            }
        }
    }

    /** 지금 화면에서 누를 수 있는 '더보기' 버튼을 하나 찾아 누르고, 그 문구를 돌려줍니다. */
    private suspend fun clickMore(view: WebView): String {
        val raw = evaluate(view, CLICK_MORE_SCRIPT)
        val label = unquote(raw)
        if (label.isBlank()) return ""
        // 스크립트가 돌려준 문구가 실제로 누를 만한 것인지 한 번 더 확인합니다.
        return if (MoreButtonPolicy.decision(label) == MoreAction.NONE) "" else label
    }

    /**
     * 검색 결과 화면이 다 그려질 때까지 살펴봅니다.
     *
     * 상단 메뉴·로그인·푸터가 아닌 '본문 결과 링크 수'가 충분해지고 화면이
     * 안정될 때까지 기다리며, 결과가 적으면 아래로 스크롤해 지연 로딩되는 결과까지 불러옵니다.
     */
    private suspend fun waitForResults(
        view: WebView,
        maxWaitMs: Long = SEARCH_WAIT_MS,
        onProgress: ((FetchProgress) -> Unit)? = null,
    ) {
        val deadline = SystemClock.uptimeMillis() + maxWaitMs
        var stable = 0
        var lastUrl = ""
        var lastResults = -1
        var lastScrollAt = 0L
        var polls = 0
        while (SystemClock.uptimeMillis() < deadline) {
            delay(POLL_MS)
            val probe = readProbe(view) ?: continue
            if (polls++ % PROGRESS_EVERY_POLLS == 0) {
                onProgress?.invoke(FetchProgress(FetchStage.RENDERING, probe.results))
            }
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

    /** 화면을 읽어 링크·글·메타 정보를 [PageContent] 로 만듭니다. */
    private suspend fun collectPage(view: WebView, accumulated: MutableMap<String, RawLink>?): PageContent {
        val raw = evaluate(view, COLLECT_SCRIPT)
        val parsed = DynamicPageParser.parse(unquote(raw))
        if (accumulated == null) return parsed
        parsed.linksOrParse().forEach { link ->
            val existing = accumulated[link.url]
            accumulated[link.url] = when {
                existing == null -> link
                existing.text.isBlank() && link.text.isNotBlank() -> existing.copy(text = link.text)
                else -> existing.copy(
                    downloadAttr = existing.downloadAttr || link.downloadAttr,
                    media = existing.media || link.media,
                    image = existing.image || link.image,
                    embed = existing.embed || link.embed,
                    adContext = existing.adContext || link.adContext,
                )
            }
        }
        return parsed.copy(links = accumulated.values.toList())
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

    /** 문서 상태·DOM 크기·글자 수·남은 사진 수(안정화 판정용). */
    private suspend fun readSample(view: WebView): PageSample? {
        val raw = evaluate(view, SAMPLE_SCRIPT)
        val json = runCatching { JSONObject(unquote(raw)) }.getOrNull() ?: return null
        return PageSample(
            complete = json.optBoolean("ready", false),
            height = json.optInt("height", 0),
            elements = json.optInt("elements", 0),
            textLength = json.optInt("textLength", 0),
            pendingImages = json.optInt("pendingImages", 0),
            linkCount = json.optInt("linkCount", 0),
            atBottom = json.optBoolean("atBottom", false),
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
        private const val SETTLE_DELAY_MS = 600L
        private const val POLL_MS = 350L
        private const val SEARCH_WAIT_MS = ScrapeLimits.MAX_SEARCH_WAIT_MS
        private const val RETRY_DELAY_MS = 1_200L
        private const val SCROLL_INTERVAL_MS = 900L
        private const val MORE_CLICK_DELAY_MS = 900L

        /** 진행 문구를 몇 번 폴링마다 한 번씩 올릴지(350ms × 2 = 0.7초). */
        private const val PROGRESS_EVERY_POLLS = 2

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

        /** 문서 상태·DOM 크기·글자 수·남은 사진 수를 돌려줍니다. */
        val SAMPLE_SCRIPT: String = """
            (function () {
              try {
                var imgs = document.images || [];
                var pending = 0;
                for (var i = 0; i < imgs.length; i++) {
                  if (!imgs[i].complete) pending++;
                }
                var body = document.body;
                var html = document.documentElement;
                var height = Math.max(body ? body.scrollHeight : 0, html ? html.scrollHeight : 0);
                var textLength = body && body.innerText ? body.innerText.length : 0;
                var atBottom = (window.innerHeight + window.scrollY) >= (height - 8);
                return JSON.stringify({
                  ready: document.readyState === 'complete',
                  height: height,
                  elements: document.getElementsByTagName('*').length,
                  textLength: textLength,
                  pendingImages: pending,
                  linkCount: document.links ? document.links.length : 0,
                  atBottom: atBottom
                });
              } catch (e) {
                return JSON.stringify({ ready: true, height: 0, elements: 0, textLength: 0, pendingImages: 0, linkCount: 0, atBottom: true });
              }
            })()
        """.trimIndent()

        /** 보이는 '더보기'·'다음' 버튼 하나를 찾아 누르고 그 문구를 돌려줍니다. */
        val CLICK_MORE_SCRIPT: String = """
            (function () {
              try {
                function label(el) {
                  return (el.innerText || el.textContent || el.getAttribute('aria-label') || '')
                    .replace(/\s+/g, ' ').trim();
                }
                var els = document.querySelectorAll('a[href],button,[role=button],input[type=button],input[type=submit]');
                var best = null, bestScore = 0;
                for (var i = 0; i < els.length && i < 4000; i++) {
                  var el = els[i];
                  var text = label(el);
                  if (!text || text.length > 24) continue;
                  var key = text.toLowerCase().replace(/[^a-z0-9가-힣]/g, '');
                  var score = 0;
                  if (/^(더보기|결과더보기|검색결과더보기|더많은결과|더많은검색결과|결과더불러오기|더불러오기|펼치기|더펼치기)$/.test(key)) score = 3;
                  else if (/^(moreresults|showmore|loadmore|seemore|viewmore|more)$/.test(key)) score = 3;
                  else if (/^(다음|다음페이지)$/.test(key)) score = 1;
                  else if (/^(next|nextpage)$/.test(key)) score = 1;
                  if (score <= bestScore) continue;
                  var rect = el.getBoundingClientRect();
                  if (rect.width < 4 || rect.height < 4) continue;
                  best = el;
                  bestScore = score;
                }
                if (!best) return '';
                var out = label(best);
                try { best.scrollIntoView({ block: 'center' }); } catch (e) {}
                if (best.tagName === 'A' && best.getAttribute('target')) best.removeAttribute('target');
                best.click();
                return out;
              } catch (e) { return ''; }
            })()
        """.trimIndent()

        /**
         * DOM 의 링크·글·메타·사진·동영상·파일을 JSON 으로 모으는 스크립트.
         *
         * - 같은 출처(same-origin)라 읽을 수 있는 iframe 안의 내용도 함께 봅니다.
         * - 광고 슬롯·스폰서 상자 안의 링크는 `a:true` 로 표시해 탐색에서 빼게 합니다.
         * - 광고 전용 iframe(더블클릭·구글 광고 등)은 건너뜁니다.
         */
        val COLLECT_SCRIPT: String = """
            (function () {
              try {
                var base = document.baseURI;
                var out = [], seen = {}, limit = 6000;
                var snippets = {}, sources = {};
                var imageSet = {}, videoSet = {}, fileSet = {};
                function abs(u) { try { return new URL(u, document.baseURI).href; } catch (e) { return ''; } }
                function clean(t) { return (t || '').replace(/\s+/g, ' ').trim(); }
                function hostOf(u) { try { return new URL(u, document.baseURI).hostname.toLowerCase(); } catch (e) { return ''; } }
                function adHost(h) {
                  var hosts = ['doubleclick.net','googlesyndication.com','googleadservices.com',
                    'adservice.google.','taboola.com','outbrain.com','criteo.com','criteo.net',
                    'adnxs.com','popads.net','propellerads.com','adcr.naver.com','ad.naver.com',
                    'display.ad.daum.net','ad.daum.net'];
                  for (var i = 0; i < hosts.length; i++) {
                    if (h === hosts[i] || h.slice(-(hosts[i].length + 1)) === '.' + hosts[i] || h.indexOf(hosts[i]) === 0) return true;
                  }
                  return false;
                }
                function inAd(el) {
                  try {
                    var node = el, depth = 0;
                    while (node && depth < 6) {
                      var cls = ((node.getAttribute && node.getAttribute('class')) || '') + ' ' +
                                ((node.getAttribute && node.getAttribute('id')) || '');
                      var mark = cls.toLowerCase();
                      if (/(adsbygoogle|adslot|ad-slot|ad_slot|ad-banner|adbanner|advertisement|ad-container|ad_container|adwrap|ad-wrap|sponsor|sponsored|promoted)/.test(mark)) return true;
                      if (node.hasAttribute && (node.hasAttribute('data-ad') || node.hasAttribute('data-ad-slot'))) return true;
                      var aria = ((node.getAttribute && node.getAttribute('aria-label')) || '').toLowerCase();
                      if (aria.indexOf('광고') >= 0 || aria.indexOf('advertisement') >= 0) return true;
                      node = node.parentElement; depth++;
                    }
                  } catch (e) {}
                  return false;
                }
                function push(u, t, d, m, i, e, a) {
                  u = abs(u || '');
                  if (!u || !/^https?:/i.test(u)) return;
                  if (seen[u]) return;
                  seen[u] = 1;
                  out.push({ u: u, t: clean(t).slice(0, 300), d: !!d, m: !!m, i: !!i, e: !!e, a: !!a });
                }
                function tiny(u) {
                  return /(1x1|spacer|pixel|beacon|tracking|transparent\.png|blank\.gif|clear\.gif|favicon|\/icon|\/icons\/|sprite|logo|badge|banner|\/btn_|button_|avatar|\/profile\/|thumb_)/i.test(u);
                }
                function addImage(u, alt) {
                  u = abs(u || '');
                  if (!u || !/^https?:/i.test(u)) return;
                  if (tiny(u) || adHost(hostOf(u))) return;
                  if (!imageSet[u]) imageSet[u] = clean(alt).slice(0, 120);
                }
                function addVideo(u) {
                  u = abs(u || '');
                  if (!u || !/^https?:/i.test(u)) return;
                  if (adHost(hostOf(u))) return;
                  videoSet[u] = 1;
                }
                function addFile(u) {
                  u = abs(u || '');
                  if (!u || !/^https?:/i.test(u)) return;
                  if (adHost(hostOf(u))) return;
                  fileSet[u] = 1;
                }
                function collectRoot(doc, isFrame) {
                  var els = doc.querySelectorAll('a[href],area[href],[data-href],[data-url],[data-download-url],[data-file],[data-link]');
                  for (var i = 0; i < els.length && out.length < limit; i++) {
                    var el = els[i];
                    var href = el.getAttribute('href') || el.getAttribute('data-href') ||
                               el.getAttribute('data-url') || el.getAttribute('data-download-url') ||
                               el.getAttribute('data-file') || el.getAttribute('data-link');
                    var text = el.innerText || el.textContent ||
                               el.getAttribute('title') || el.getAttribute('aria-label') || '';
                    var dl = el.hasAttribute('download') || el.hasAttribute('data-download-url');
                    push(href, text, dl, false, false, false, inAd(el));
                    var check = abs(href || '');
                    if (/\.(pdf|docx?|xlsx?|pptx?|hwp|hwpx|zip|rar|7z|txt|csv|tsv)(\?|#|$)/i.test(check)) addFile(check);
                  }
                  var media = doc.querySelectorAll('video[src],video source[src],audio source[src],iframe[src],embed[src]');
                  for (var j = 0; j < media.length && out.length < limit; j++) {
                    var m = media[j];
                    var tag = (m.tagName || '').toLowerCase();
                    var framed = (tag === 'iframe' || tag === 'embed');
                    var src = m.getAttribute('src');
                    push(src, m.getAttribute('title') || m.getAttribute('aria-label') || '', false, true, false, framed,
                         framed && (inAd(m) || adHost(hostOf(src))));
                    if (src && (/\.(mp4|m3u8|mpd|webm|mkv|mov)(\?|#|$)/i.test(src) || /(\/embed\/|\/player\/|\/video\/)/i.test(src))) addVideo(src);
                  }
                  var videos = doc.querySelectorAll('video');
                  for (var p = 0; p < videos.length; p++) {
                    var poster = videos[p].getAttribute('poster');
                    if (poster) addImage(poster, '영상 표지');
                  }
                  var imgs = doc.querySelectorAll('img');
                  for (var k = 0; k < imgs.length && out.length < limit; k++) {
                    var im = imgs[k];
                    var w = parseInt(im.getAttribute('width') || '0', 10) || 0;
                    var hgt = parseInt(im.getAttribute('height') || '0', 10) || 0;
                    if ((w > 0 && w <= 2) || (hgt > 0 && hgt <= 2)) continue;
                    var isrc = im.getAttribute('src') || im.getAttribute('data-src') ||
                                im.getAttribute('data-original') || im.getAttribute('data-lazy-src') || '';
                    var alt = im.getAttribute('alt') || im.getAttribute('title') || '';
                    push(isrc, alt, false, false, true);
                    addImage(isrc, alt);
                    var set = im.getAttribute('srcset') || im.getAttribute('data-srcset') || '';
                    if (set) {
                      var best = '', bestWeight = -1;
                      var parts = set.split(',');
                      for (var q = 0; q < parts.length; q++) {
                        var bits = parts[q].trim().split(/\s+/);
                        var cand = bits[0] || '';
                        var weight = parseFloat((bits[1] || '0').replace(/[wx]/, '')) || 0;
                        if (cand && weight >= bestWeight) { best = cand; bestWeight = weight; }
                      }
                      if (best && best !== isrc) { push(best, alt, false, false, true); addImage(best, alt); }
                    }
                  }
                  var pics = doc.querySelectorAll('picture source');
                  for (var r = 0; r < pics.length; r++) {
                    var pset = pics[r].getAttribute('srcset') || pics[r].getAttribute('data-srcset') || '';
                    if (pset) {
                      var pparts = pset.split(',');
                      if (pparts.length) addImage(pparts[pparts.length - 1].trim().split(/\s+/)[0]);
                    }
                  }
                }

                collectRoot(document, false);

                // 같은 출처라 읽을 수 있는 iframe 안의 본문·미디어·링크도 함께 봅니다.
                var frames = document.querySelectorAll('iframe[src]');
                for (var f = 0; f < frames.length && f < 30; f++) {
                  var fe = frames[f];
                  if (inAd(fe) || adHost(hostOf(fe.getAttribute('src')))) continue;
                  try {
                    var fdoc = fe.contentDocument;
                    if (!fdoc || !fdoc.body) continue;
                    var ftext = fdoc.body.innerText || '';
                    if (ftext.length < 20 && fdoc.querySelectorAll('a[href]').length === 0) continue;
                    collectRoot(fdoc, true);
                  } catch (e) {}
                }

                // 메타 정보
                function meta(sel) {
                  var el = document.querySelector(sel);
                  return el ? clean(el.getAttribute('content') || '') : '';
                }
                var description = meta('meta[name=description]') ||
                  meta('meta[property=og:description]') || meta('meta[name=twitter:description]');
                var author = meta('meta[name=author]') || meta('meta[property=article:author]');
                if (!author) {
                  var ae = document.querySelector('[rel=author],[itemprop=author],.author,.byline');
                  if (ae) author = clean(ae.textContent);
                }
                var published = meta('meta[property=article:published_time]') ||
                  meta('meta[name=pubdate]') || meta('meta[name=date]');
                if (!published) {
                  var te = document.querySelector('time[datetime],[itemprop=datePublished]');
                  if (te) published = te.getAttribute('datetime') || te.getAttribute('content') || clean(te.textContent);
                }
                var canonical = '';
                var ce = document.querySelector('link[rel=canonical]');
                if (ce) canonical = abs(ce.getAttribute('href'));

                var ogImage = meta('meta[property=og:image]') || meta('meta[property=og:image:url]') ||
                  meta('meta[property=og:image:secure_url]') || meta('meta[name=twitter:image]');
                if (ogImage) addImage(ogImage, '대표 사진');
                var ogVideo = meta('meta[property=og:video]') || meta('meta[property=og:video:url]') ||
                  meta('meta[property=og:video:secure_url]');
                if (ogVideo) addVideo(ogVideo);

                // CSS background-image — 인라인 style 이 있는 요소만 봅니다.
                var styled = document.querySelectorAll('[style*=background],[data-bg],[data-background-image]');
                for (var s = 0; s < styled.length && s < 400; s++) {
                  var st = styled[s].getAttribute('style') || '';
                  var re = /url\((['"]?)([^)'"]+)\1\)/gi;
                  var mm;
                  while ((mm = re.exec(st)) !== null) addImage(mm[2]);
                  addImage(styled[s].getAttribute('data-bg'));
                  addImage(styled[s].getAttribute('data-background-image'));
                }

                // 주요 헤딩
                var headings = [], hSeen = {};
                var hs = document.querySelectorAll('h1,h2,h3');
                for (var hh = 0; hh < hs.length && headings.length < 40; hh++) {
                  var ht = clean(hs[hh].innerText || hs[hh].textContent);
                  if (ht && !hSeen[ht]) { hSeen[ht] = 1; headings.push(ht.slice(0, 200)); }
                }

                // 본문 — 머리말·꼬리말·메뉴·광고·스크립트를 뺀 글
                var content = '';
                try {
                  var copy = document.body.cloneNode(true);
                  var trash = copy.querySelectorAll('script,style,noscript,template,svg,canvas,form,nav,header,footer,aside,iframe,[role=navigation],[role=banner],[role=contentinfo],[aria-hidden=true],[hidden]');
                  for (var t1 = 0; t1 < trash.length; t1++) { if (trash[t1].parentNode) trash[t1].parentNode.removeChild(trash[t1]); }
                  var adBoxes = copy.querySelectorAll('[class],[id]');
                  for (var t2 = 0; t2 < adBoxes.length; t2++) {
                    var box = adBoxes[t2];
                    var mark2 = (((box.className && box.className.toString) ? box.className.toString() : '') + ' ' + (box.id || '')).toLowerCase();
                    if (/(adsbygoogle|adslot|ad-slot|ad_slot|advertisement|ad-container|ad_container|adwrap|ad-wrap|sponsor|sponsored|promoted)/.test(mark2)) {
                      if (box.parentNode) box.parentNode.removeChild(box);
                    }
                  }
                  content = clean(copy.innerText || copy.textContent || '').slice(0, 60000);
                } catch (e) {}

                // 검색 결과 카드의 설명·출처
                function naverNav(h) {
                  var nav = ['search.naver.com','m.search.naver.com','help.naver.com','accounts.naver.com',
                    'nid.naver.com','mail.naver.com','keep.naver.com','mkt.naver.com','adcr.naver.com',
                    'ad.naver.com','section.naver.com','finance.naver.com','sports.naver.com'];
                  for (var n = 0; n < nav.length; n++) {
                    if (h === nav[n] || h.slice(-(nav[n].length + 1)) === '.' + nav[n]) return true;
                  }
                  return false;
                }
                try {
                  var cards = document.querySelectorAll('div.g,div.MjjYud,li.b_algo,.bx,.total_wrap li,.news_area,.list_news li,div[data-hveid]');
                  for (var c = 0; c < cards.length && c < 80; c++) {
                    var card = cards[c];
                    var ca = card.querySelector('a[href]');
                    if (!ca) continue;
                    var cu = abs(ca.getAttribute('href'));
                    if (!cu || !/^https?:/i.test(cu)) continue;
                    var host = hostOf(cu);
                    // 네이버 '검색 화면' 링크만 빼고, n.news.naver.com 같은 기사 링크는 남깁니다.
                    if (/google\./.test(host) || naverNav(host)) continue;
                    var sn = card.querySelector('.VwiC3b,.IsZvec,.s3v9rd,.aCOpRe,.news_dsc,.dsc_txt,.api_txt_lines,p');
                    if (sn) {
                      var snt = clean(sn.textContent);
                      if (snt.length > 10) snippets[cu] = snt.slice(0, 300);
                    }
                    var ci = card.querySelector('cite,.press,.info_group .press,.source');
                    if (ci) {
                      var sot = clean(ci.textContent);
                      if (sot) sources[cu] = sot.slice(0, 80);
                    }
                  }
                } catch (e) {}

                var body = (document.body && document.body.innerText) ? document.body.innerText : '';
                return JSON.stringify({
                  url: location.href,
                  title: document.title || '',
                  text: body.slice(0, 4000),
                  description: description,
                  content: content,
                  author: author,
                  publishedAt: published,
                  canonical: canonical,
                  headings: headings,
                  images: Object.keys(imageSet),
                  videos: Object.keys(videoSet),
                  files: Object.keys(fileSet),
                  snippets: snippets,
                  sources: sources,
                  links: out
                });
              } catch (e) {
                return JSON.stringify({ url: location.href, title: document.title || '', text: '', links: [] });
              }
            })()
        """.trimIndent()
    }
}
