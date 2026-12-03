package com.jinisoft.jiniscraper.core

import java.util.Locale

/**
 * 페이지 상태 판단 — 사람 확인이 필요한 차단 화면인지, 자바스크립트 렌더링이 필요한지.
 *
 * 캡차를 자동으로 풀지 않습니다. 화면이 차단/확인 페이지임을 알아채고 작업을 멈춰
 * 사용자가 직접 확인할 수 있게 넘기는 것까지만 합니다.
 */
object PageHeuristics {

    private val CAPTCHA_MARKERS = listOf(
        "unusual traffic",
        "자동화된 쿼리",
        "로봇이 아닙니다",
        "자동화된 요청",
        "verify you are human",
        "verify you are a human",
        "i'm not a robot",
        "recaptcha",
        "hcaptcha",
        "captcha",
    )

    private val CLOUDFLARE_MARKERS = listOf(
        "just a moment",
        "checking your browser",
        "cf-browser-verification",
        "cf-chl",
        "challenge-platform",
        "attention required",
        "ddos protection",
    )

    private val RATE_MARKERS = listOf(
        "too many requests",
        "rate limit",
        "요청이 너무 많습니다",
        "접속이 일시적으로 제한",
        "잠시 후 다시 시도",
    )

    private val SCRIPT_MARKERS = listOf(
        "enablejs",
        "enable javascript",
        "자바스크립트",
        "javascript is required",
        "javascript required",
        "noscript",
    )

    /**
     * 네이버가 자동 검색을 봇으로 보고 내려주는 차단 화면의 문구.
     *
     * 정적 요청(Http 403 + `m_search_deny_notice`)과 WebView 렌더링 화면(문구만 남는 경우) 모두
     * 이 문구가 나오면 더 읽지 않고 사람 확인으로 넘깁니다.
     */
    private val NAVER_DENY_MARKERS = listOf(
        "검색 서비스 이용이 제한되었습니다",
        "m_search_deny_notice",
        "비정상적인 검색 요청",
        "비정상적인 접근이 감지",
        "일시적으로 검색이 제한",
    )

    /** 네이버 자동 검색 차단을 사용자에게 알리는 문구. */
    const val NAVER_DENY_REASON = "네이버가 자동 검색을 제한했습니다 (검색 서비스 이용이 제한되었습니다)"

    /**
     * 사람 확인이 필요한 화면이면 이유를 돌려줍니다. 아니면 null.
     */
    fun blockReason(page: PageContent): String? {
        if (page.finalUrl.contains("consent.google.")) return "구글 동의 화면이 떴습니다"
        if (isChallengeUrl(page.finalUrl)) return "구글이 자동화된 요청으로 판단했습니다"

        val head = (page.title + " " + page.textSample.take(1500)).lowercase(Locale.ROOT)
        val html = page.html.orEmpty().lowercase(Locale.ROOT)

        // 네이버는 403/200 어느 쪽으로도 '검색 서비스 이용이 제한되었습니다' 화면을 내려줍니다.
        if (isNaverDenied(page)) return NAVER_DENY_REASON

        if (page.statusCode == 401) return "사이트가 로그인을 요구합니다 (HTTP 401)"
        if (page.statusCode == 403) return "사이트가 접속을 막았습니다 (HTTP 403)"
        if (page.statusCode == 429) return "요청이 너무 많습니다 (HTTP 429)"

        if (CAPTCHA_MARKERS.any { head.contains(it) }) return "봇 확인(캡차) 화면이 떴습니다"
        if (CLOUDFLARE_MARKERS.any { head.contains(it) }) return "Cloudflare 보안 확인 화면이 떴습니다"
        if (RATE_MARKERS.any { head.contains(it) }) return "사이트가 잠시 요청을 제한했습니다"

        val fewLinks = page.linksOrParse().size < 5
        if (fewLinks && CAPTCHA_MARKERS.any { html.contains(it) }) return "봇 확인(캡차) 화면이 떴습니다"
        if (fewLinks && CLOUDFLARE_MARKERS.any { html.contains(it) }) {
            return "Cloudflare 보안 확인 화면이 떴습니다"
        }
        if (page.statusCode == 503 && (html.contains("cloudflare") || html.contains("challenge"))) {
            return "사이트가 잠시 접속을 막고 있습니다 (HTTP 503)"
        }
        return null
    }

    /** 사람 확인 화면으로 넘어가는 주소인지(구글 sorry·동의 화면). */
    fun isChallengeUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.ROOT)
        return lower.contains("/sorry/") || lower.contains("google.com/sorry") ||
            lower.contains("consent.google.")
    }

    /**
     * 네이버가 자동 검색을 봇으로 판단해 내려주는 '검색 서비스 이용이 제한되었습니다' 화면인지.
     *
     * HTML(`m_search_deny_notice`)과 렌더링된 글(문구) 어느 쪽에 있어도 차단으로 봅니다.
     */
    fun isNaverDenied(page: PageContent): Boolean {
        val text = (page.title + " " + page.textSample).lowercase(Locale.ROOT)
        if (NAVER_DENY_MARKERS.any { text.contains(it) }) return true
        val html = page.html.orEmpty().lowercase(Locale.ROOT)
        return html.isNotEmpty() && NAVER_DENY_MARKERS.any { html.contains(it) }
    }

    /** 정적으로 받은 HTML이 비어 있어 자바스크립트 렌더링이 필요한 페이지인지. */
    fun isLikelyScriptRendered(page: PageContent, linkCount: Int): Boolean {
        if (page.html.isNullOrBlank()) return false
        if (linkCount >= 5) return false
        val body = (page.html ?: "").lowercase(Locale.ROOT)
        return SCRIPT_MARKERS.any { body.contains(it) } || linkCount == 0
    }
}

/** 검색 결과에 섞여 오는 검색엔진 자체 링크·정적 파일을 걸러냅니다. */
object NoiseFilter {

    private val ASSET_EXTENSIONS = setOf(
        "css", "js", "mjs", "png", "jpg", "jpeg", "gif", "svg", "ico", "webp",
        "woff", "woff2", "ttf", "eot", "otf", "map", "webmanifest",
    )

    private val SEARCH_NOISE_HOSTS = listOf(
        "accounts.google.com",
        "policies.google.com",
        "support.google.com",
        "myaccount.google.com",
        "business.google.com",
        "ads.google.com",
        "marketingplatform.google.com",
        "recaptcha.net",
        // 네이버 검색 화면에 섞여 오는 검색엔진 자체 링크
        "search.naver.com",
        "help.naver.com",
        "accounts.naver.com",
        "nid.naver.com",
        "mail.naver.com",
        "keep.naver.com",
        "mkt.naver.com",
        "adcr.naver.com",
    )

    fun isNoise(url: String): Boolean {
        val host = UrlTools.host(url)
        if (host.isEmpty()) return true
        if (UrlTools.isGoogleHost(host)) return true
        if (host.endsWith("gstatic.com") || host.endsWith("googleusercontent.com")) return true
        if (SEARCH_NOISE_HOSTS.any { host == it }) return true
        return isAssetFile(url)
    }

    /** css·js·폰트·아이콘 같은 '페이지가 아니라 자원' 링크인지. */
    fun isAssetFile(url: String): Boolean {
        val path = url.substringAfter("://").substringAfter('/', "").substringBefore('?')
        val ext = path.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext.isNotEmpty() && ext in ASSET_EXTENSIONS
    }
}
