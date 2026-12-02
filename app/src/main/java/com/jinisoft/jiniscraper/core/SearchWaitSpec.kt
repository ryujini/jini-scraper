package com.jinisoft.jiniscraper.core

import java.net.URI
import java.util.Locale

/**
 * 검색 결과 페이지가 실제로 그려질 때까지 기다릴지 판단하는 규칙(순수 로직).
 *
 * 구글은 처음 몇 초 동안 자바스크립트 확인·동의·리다이렉트 화면을 거친 뒤에야
 * 실제 결과를 그립니다. 그 사이에 읽으면 링크가 0개로 보이기 때문에,
 * 검색 결과 주소인지 알아보고 충분히 기다립니다.
 */
object SearchWaitSpec {

    /** 결과가 그려졌다고 볼 최소 링크 수. */
    const val MIN_RESULT_ANCHORS = 10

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
        if (host == "google.com" || host.endsWith(".google.com") ||
            host.endsWith(".google.co.kr") || host == "google.co.kr"
        ) {
            return path.startsWith("/search") || path.startsWith("/m")
        }
        if (host == "search.naver.com" || host == "m.search.naver.com") return true
        if (host.endsWith(".naver.com") && path.startsWith("/search")) return true
        return false
    }

    /** 사람 확인이 필요한 화면(구글 sorry·동의, 캡차)인지. */
    fun isChallenge(url: String, text: String): Boolean {
        val lowerUrl = url.lowercase(Locale.ROOT)
        if (lowerUrl.contains("/sorry/") || lowerUrl.contains("consent.google.")) return true
        val body = text.lowercase(Locale.ROOT)
        return listOf(
            "unusual traffic",
            "자동화된 쿼리",
            "로봇이 아닙니다",
            "verify you are human",
            "i'm not a robot",
            "recaptcha",
            "hcaptcha",
        ).any { body.contains(it) }
    }

    /** 결과가 다 그려졌는지: 링크가 충분히 많고, 화면이 complete 이며, 안정됐는지. */
    fun isReady(anchors: Int, documentComplete: Boolean, noResults: Boolean, blocked: Boolean): Boolean {
        if (blocked || noResults) return true
        return documentComplete && anchors >= MIN_RESULT_ANCHORS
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
     * 정적으로 받은 페이지가 '검색 결과처럼 보이지만 실제 결과 링크는 없는' 경우
     * WebView 로 다시 그려야 합니다.
     */
    fun needsRendering(page: PageContent, searchUrl: String): Boolean {
        if (!isSearchResultsPage(searchUrl)) return false
        val searchHost = hostOf(searchUrl)
        if (searchHost.isEmpty()) return false
        val external = page.linksOrParse().count { link ->
            val host = hostOf(link.url)
            host.isNotEmpty() && host != searchHost && !host.endsWith(".google.com") &&
                !host.endsWith(".google.co.kr") && !host.endsWith("gstatic.com") &&
                !host.endsWith(".naver.com")
        }
        return external < 3
    }
}
