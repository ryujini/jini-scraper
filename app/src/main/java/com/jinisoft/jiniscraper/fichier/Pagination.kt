package com.jinisoft.jiniscraper.fichier

import com.jinisoft.jiniscraper.core.UrlTools
import org.jsoup.Jsoup

/**
 * 목록 페이지에서 '다음 페이지' 주소를 찾습니다.
 *
 * 이 사이트(WordPress + wp-pagenavi)는 `<a class="nextpostslink" rel="next">` 로,
 * 다른 모양의 목록은 `a.next.page-numbers`, `link[rel=next]` 등으로 다음 장을 가리킵니다.
 */
object Pagination {

    private val SELECTORS = listOf(
        "a.next.page-numbers[href]",
        "a.nextpostslink[href]",
        "a[rel=next][href]",
        ".wp-pagenavi a.next[href]",
        ".pagination a.next[href]",
        "a.pagination-next[href]",
        "link[rel=next][href]",
    )

    /** 다음 페이지 주소. 없으면 null. */
    fun nextUrl(html: String?, pageUrl: String): String? {
        if (html.isNullOrBlank()) return null
        val doc = runCatching { Jsoup.parse(html, pageUrl) }.getOrNull() ?: return null
        for (selector in SELECTORS) {
            val element = doc.selectFirst(selector) ?: continue
            val href = element.attr("href").trim()
            if (href.isEmpty() || href.startsWith("#") || href.startsWith("javascript", ignoreCase = true)) {
                continue
            }
            val resolved = UrlTools.resolve(pageUrl, href) ?: continue
            if (resolved.startsWith("http", ignoreCase = true) && key(resolved) != key(pageUrl)) {
                return resolved
            }
        }
        return null
    }

    /** 주소 비교용 열쇠(끝의 `/`·`#` 뒤 조각·대문자 차이를 없앱니다). */
    fun key(url: String): String {
        val noFragment = url.trim().substringBefore('#')
        val scheme = noFragment.substringBefore("://", missingDelimiterValue = "")
        val rest = if (scheme.isEmpty()) noFragment else noFragment.substringAfter("://")
        val host = rest.substringBefore('/').lowercase()
        val path = rest.substringAfter('/', missingDelimiterValue = "").trimEnd('/')
        return host + "/" + path.lowercase()
    }
}
