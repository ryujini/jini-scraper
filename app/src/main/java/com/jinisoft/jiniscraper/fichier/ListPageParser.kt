package com.jinisoft.jiniscraper.fichier

import com.jinisoft.jiniscraper.core.RawLink
import com.jinisoft.jiniscraper.core.UrlTools
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/**
 * 목록·검색 페이지에서 '글 제목 + 상세 페이지 주소'를 뽑습니다.
 *
 * 이 사이트(Blogger 기반)는 결과 카드가 `h2.post-title.entry-title > a` 모양입니다.
 * 다른 모양의 목록 페이지에서도 쓸 수 있게 `article`·`.post` 안의 제목 링크를 함께 봅니다.
 */
object ListPageParser {

    data class Entry(val title: String, val url: String)

    private val TITLE_SELECTORS = listOf(
        "h1.post-title a[href]",
        "h2.post-title a[href]",
        "h3.post-title a[href]",
        "h1.entry-title a[href]",
        "h2.entry-title a[href]",
        "h3.entry-title a[href]",
        "article h1 a[href]",
        "article h2 a[href]",
        "article h3 a[href]",
        ".post h2 a[href]",
        ".post h3 a[href]",
    )

    fun parse(html: String, baseUrl: String, limit: Int = FichierRequest.DEFAULT_MAX_ITEMS): List<Entry> {
        if (html.isBlank()) return emptyList()
        val doc = runCatching { Jsoup.parse(html, baseUrl) }.getOrNull() ?: return emptyList()
        val baseHost = FichierLinks.hostOf(baseUrl)
        val found = LinkedHashMap<String, Entry>()

        for (selector in TITLE_SELECTORS) {
            for (anchor in doc.select(selector)) {
                add(anchor, baseUrl, baseHost, limit, found)
                if (found.size >= limit) return found.values.toList()
            }
        }
        return found.values.toList()
    }

    /** 동적(WebView)으로 읽은 목록처럼 링크 목록만 있을 때. */
    fun parseLinks(
        links: List<RawLink>,
        baseUrl: String,
        limit: Int = FichierRequest.DEFAULT_MAX_ITEMS,
    ): List<Entry> {
        val baseHost = FichierLinks.hostOf(baseUrl)
        val found = LinkedHashMap<String, Entry>()
        for (link in links) {
            val url = if (link.url.startsWith("http")) link.url else UrlTools.resolve(baseUrl, link.url).orEmpty()
            val title = link.text.trim()
            if (!accept(url, title, baseHost)) continue
            found.putIfAbsent(url, Entry(title, url))
            if (found.size >= limit) break
        }
        return found.values.toList()
    }

    private fun add(
        anchor: Element,
        baseUrl: String,
        baseHost: String,
        limit: Int,
        found: MutableMap<String, Entry>,
    ) {
        val href = anchor.attr("href").trim()
        if (href.isEmpty()) return
        val url = UrlTools.resolve(baseUrl, href) ?: return
        val title = anchor.text().trim().ifBlank { anchor.attr("title").trim() }
            .ifBlank { anchor.selectFirst("img[alt]")?.attr("alt").orEmpty().trim() }
        if (!accept(url, title, baseHost)) return
        found.putIfAbsent(url, Entry(title, url))
    }

    private fun accept(url: String, title: String, baseHost: String): Boolean {
        if (!url.startsWith("http", ignoreCase = true)) return false
        if (FichierLinks.isListNoise(url)) return false
        if (FichierLinks.hostOf(url) != baseHost) return false
        if (title.length < 2) return false
        return true
    }
}
