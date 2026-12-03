package com.jinisoft.jiniscraper.core

import java.net.URI
import java.util.Locale

/**
 * 검색 결과 페이지가 실제로 그려질 때까지 기다릴지 판단하는 규칙(순수 로직).
 *
 * 구글은 처음 몇 초 동안 자바스크립트 확인·동의·리다이렉트 화면을 거친 뒤에야
 * 실제 결과를 그립니다. 그 사이에 읽으면 링크가 0개로 보이기 때문에,
 * 검색 결과 주소인지 알아보고 충분히 기다립니다.
 *
 * 예전에는 `<a>` 태그 개수(상단 메뉴·로그인·푸터 포함)만 세서, 본문 결과가 아직 다 그려지기 전에
 * '준비됨'으로 읽어 버릴 수 있었습니다. 이제는 **실제 외부/본문 결과 링크 수**를 기준으로 봅니다.
 */
object SearchWaitSpec {

    /** 예전 기준(전체 `<a>` 개수). 호환용으로 남겨 둡니다. */
    const val MIN_RESULT_ANCHORS = 10

    /** 결과가 다 그려졌다고 볼 최소 '본문 결과 링크' 수. */
    const val MIN_RESULT_LINKS = 6

    /** 정적 HTML 을 WebView 로 다시 그릴지 판단할 최소 결과 링크 수. */
    const val MIN_RENDERED_RESULTS = 3

    /** 화면이 안정된 뒤 한 번 더 같은 값을 보면 결과가 다 그려진 것으로 봅니다. */
    const val STABLE_POLLS = 2

    fun hostOf(url: String): String = runCatching {
        URI(url).host.orEmpty().lowercase(Locale.ROOT)
    }.getOrDefault("")

    /** 구글·네이버의 '검색 결과' 주소인지. */
    fun isSearchResultsPage(url: String): Boolean {
        val host = hostOf(url)
        if (host.isEmpty()) return false
        val path = runCatching { URI(url).path.orEmpty() }.getOrDefault("")
        if (GoogleSerpFilter.isGoogleFamily(host)) {
            return path.startsWith("/search") || path.startsWith("/m")
        }
        if (host == "search.naver.com" || host == "m.search.naver.com") return true
        if (host.endsWith(".naver.com") && path.startsWith("/search")) return true
        return false
    }

    /** 사람 확인이 필요한 화면(구글 sorry·동의, 캡차, 네이버 검색 제한)인지. */
    fun isChallenge(url: String, text: String): Boolean {
        if (PageHeuristics.isChallengeUrl(url)) return true
        val body = text.lowercase(Locale.ROOT)
        return listOf(
            "unusual traffic",
            "자동화된 쿼리",
            "로봇이 아닙니다",
            "verify you are human",
            "i'm not a robot",
            "recaptcha",
            "hcaptcha",
            // 네이버 모바일 검색 차단 화면
            "검색 서비스 이용이 제한되었습니다",
            "m_search_deny_notice",
        ).any { body.contains(it) }
    }

    /** 전체 `<a>` 개수 기준의 예전 판정(다른 화면과의 호환용). */
    fun isReady(anchors: Int, documentComplete: Boolean, noResults: Boolean, blocked: Boolean): Boolean {
        if (blocked || noResults) return true
        return documentComplete && anchors >= MIN_RESULT_ANCHORS
    }

    /**
     * 실제 결과 링크 수 기준 판정.
     *
     * 상단 메뉴·로그인·푸터 링크는 [countResultLinks]에서 이미 빠지므로, 본문 결과가
     * 충분히 그려졌는지를 훨씬 정확하게 봅니다.
     */
    fun isResultsReady(
        resultLinks: Int,
        documentComplete: Boolean,
        noResults: Boolean,
        blocked: Boolean,
    ): Boolean {
        if (blocked || noResults) return true
        return documentComplete && resultLinks >= MIN_RESULT_LINKS
    }

    /** 검색 결과가 없다는 안내 문구가 보이는지. */
    fun saysNoResults(text: String): Boolean {
        val body = text.lowercase(Locale.ROOT)
        return listOf(
            "일치하는 검색결과가 없습니다",
            "검색 결과가 없습니다",
            "검색결과가 없습니다",
            "did not match any documents",
            "no results found",
            "검색어와 일치하는",
        ).any { body.contains(it) }
    }

    /**
     * 실제 검색 결과로 볼 수 있는 링크 수.
     *
     * 구글 SERP 는 계정·정책·검색 탭·설정 링크를 빼고, 네이버는 네이버 '검색' 자체 링크를 뺍니다.
     * (상단 메뉴/로그인/푸터가 결과 수에 섞이지 않게 하는 것이 핵심입니다.)
     *
     * 다만 네이버 뉴스 검색의 핵심 결과인 `n.news.naver.com`·`news.naver.com` 기사는
     * 네이버 주소라도 반드시 결과로 세야 합니다. 예전에는 `.naver.com` 을 통째로 빼서
     * 기사 링크만 있는 검색 결과가 '0건'으로 판정됐습니다.
     */
    fun countResultLinks(links: List<RawLink>, searchUrl: String): Int {
        val searchHost = hostOf(searchUrl)
        if (searchHost.isEmpty()) return 0
        val google = GoogleSerpFilter.isGoogleFamily(searchHost)
        val naver = searchHost == "search.naver.com" || searchHost.endsWith(".naver.com")
        return links.count { link ->
            val host = hostOf(link.url)
            if (host.isEmpty()) return@count false
            when {
                google -> !GoogleSerpFilter.isSerpNoise(link.url)
                naver -> isNaverResultLink(host, link.url, searchHost)
                else -> host != searchHost
            }
        }
    }

    /** 네이버 검색 결과로 세야 하는 링크인지 — 뉴스 기사 호스트는 네이버 주소라도 결과입니다. */
    private fun isNaverResultLink(host: String, url: String, searchHost: String): Boolean {
        if (host.endsWith("pstatic.net")) return false
        if (NewsDetector.isNewsHost(host)) return true
        return host != searchHost && !host.endsWith(".naver.com")
    }

    /**
     * 정적으로 받은 페이지가 '검색 결과처럼 보이지만 실제 결과 링크는 없는' 경우
     * WebView 로 다시 그려야 합니다.
     */
    fun needsRendering(page: PageContent, searchUrl: String): Boolean {
        if (!isSearchResultsPage(searchUrl)) return false
        if (hostOf(searchUrl).isEmpty()) return false
        return countResultLinks(page.linksOrParse(), searchUrl) < MIN_RENDERED_RESULTS
    }
}
