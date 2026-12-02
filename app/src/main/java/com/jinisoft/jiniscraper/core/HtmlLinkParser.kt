package com.jinisoft.jiniscraper.core

import org.jsoup.Jsoup

/**
 * 정적 HTML에서 링크를 뽑습니다(Jsoup).
 *
 * `<a href>` 뿐 아니라 `data-href`·`data-url`·`data-download-url` 같은 속성에 숨은
 * 링크(요즘 게시판·다운로드 페이지에서 흔함)도 함께 줍습니다.
 */
object HtmlLinkParser {

    private val URL_ATTRS = listOf("data-href", "data-url", "data-download-url", "data-link", "data-file")

    fun parse(html: String, baseUrl: String): List<RawLink> {
        if (html.isBlank()) return emptyList()
        val doc = runCatching { Jsoup.parse(html, baseUrl) }.getOrNull() ?: return emptyList()
        val found = LinkedHashMap<String, RawLink>()

        fun add(href: String?, text: String, downloadAttr: Boolean) {
            if (href.isNullOrBlank()) return
            val resolved = UrlTools.resolve(baseUrl, href) ?: return
            val clean = UrlTools.normalize(UrlTools.unwrap(resolved))
            if (clean.isBlank() || !UrlTools.isHttp(clean)) return
            val label = text.replace(Regex("\\s+"), " ").trim().take(300)
            val existing = found[clean]
            found[clean] = when {
                existing == null -> RawLink(clean, label, downloadAttr)
                existing.text.isBlank() && label.isNotBlank() -> existing.copy(text = label)
                downloadAttr && !existing.downloadAttr -> existing.copy(downloadAttr = true)
                else -> existing
            }
        }

        doc.select("a[href], area[href]").forEach { el ->
            val text = el.text().ifBlank { el.attr("title") }.ifBlank { el.attr("aria-label") }
            add(el.attr("href"), text, el.hasAttr("download"))
        }

        doc.select(URL_ATTRS.joinToString(", ") { "[$it]" }).forEach { el ->
            URL_ATTRS.forEach { attr ->
                if (el.hasAttr(attr)) {
                    val text = el.text().ifBlank { el.attr("title") }
                    add(el.attr(attr), text, attr.contains("download"))
                }
            }
        }

        doc.select("video[src], source[src], iframe[src], embed[src], track[src]").forEach { el ->
            val text = el.attr("title").ifBlank { el.attr("aria-label") }
            val resolved = UrlTools.resolve(baseUrl, el.attr("src")) ?: return@forEach
            val clean = UrlTools.normalize(UrlTools.unwrap(resolved))
            if (!UrlTools.isHttp(clean)) return@forEach
            val existing = found[clean]
            found[clean] = if (existing == null) {
                RawLink(clean, text.replace(Regex("\\s+"), " ").trim().take(300), media = true)
            } else {
                existing.copy(media = true)
            }
        }

        return found.values.toList()
    }

    fun title(html: String): String =
        runCatching { Jsoup.parse(html).title() }.getOrDefault("")

    /** 사람이 읽는 본문 앞부분(캡차 안내를 알아보는 데 씁니다). */
    fun textSample(html: String, limit: Int = 2000): String =
        runCatching { Jsoup.parse(html).body()?.text().orEmpty().take(limit) }.getOrDefault("")
}
