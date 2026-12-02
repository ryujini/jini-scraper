package com.jinisoft.jiniscraper.core

import java.util.Locale

/**
 * 탐색할 링크 고르기 — 키워드 관련성, 페이지네이션 우선순위, SNS·로그인 링크 제외.
 */
object LinkRanker {

    private val SOCIAL_HOSTS = listOf(
        "facebook.com",
        "twitter.com",
        "x.com",
        "instagram.com",
        "linkedin.com",
        "tiktok.com",
        "pinterest.com",
        "band.us",
        "threads.net",
    )

    private val AUTH_PATH_MARKERS = listOf(
        "/login",
        "/signin",
        "/signup",
        "/signup",
        "/join",
        "/register",
        "/auth/",
        "/oauth",
    )

    private val PAGINATION_WORDS = listOf("다음", "next", "다음 페이지", "다음글", "next page", "»", "›")

    private val PAGE_QUERY = Regex(
        "(^|&)(page|p|pg|start|offset|pageNo|pageIndex|pageNum)=[0-9]+",
        RegexOption.IGNORE_CASE,
    )

    fun isExcluded(url: String): Boolean {
        val host = UrlTools.host(url)
        if (host.isEmpty()) return true
        if (SOCIAL_HOSTS.any { host == it || host.endsWith(".$it") }) return true
        val path = url.substringAfter("://").substringAfter('/', "").substringBefore('?').lowercase(Locale.ROOT)
        return AUTH_PATH_MARKERS.any { "/$path".contains(it) }
    }

    fun isPagination(text: String, url: String): Boolean {
        val label = text.lowercase(Locale.ROOT).trim()
        if (PAGINATION_WORDS.any { label == it }) return true
        if (label.length <= 12 && (label.contains("다음") || label.contains("next"))) return true
        val query = url.substringAfter('?', "").lowercase(Locale.ROOT)
        return query.isNotEmpty() && PAGE_QUERY.containsMatchIn(query)
    }

    fun score(link: RawLink, keyword: String): Int {
        var score = 0
        val text = link.text.lowercase(Locale.ROOT)
        val groups = KeywordMatcher.groups(keyword)
        if (groups.isNotEmpty() && text.isNotEmpty()) {
            score += when {
                groups.any { group -> group.all { text.contains(it) } } -> 40
                groups.any { group -> group.any { text.contains(it) } } -> 20
                else -> 0
            }
        }
        if (isPagination(link.text, link.url)) score += 15
        return score
    }

    /** 키워드가 걸린 링크와 '다음 페이지'를 앞으로 당깁니다(나머지는 원래 순서 유지). */
    fun rank(links: List<RawLink>, keyword: String): List<RawLink> =
        links.sortedByDescending { score(it, keyword) }

    fun matches(text: String, url: String, keyword: String): Boolean =
        KeywordMatcher.matches(text, url, keyword)
}
