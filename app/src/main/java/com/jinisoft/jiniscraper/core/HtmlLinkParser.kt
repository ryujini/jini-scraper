package com.jinisoft.jiniscraper.core

import org.jsoup.Jsoup

/**
 * 정적 HTML에서 링크를 뽑습니다(Jsoup).
 *
 * `<a href>` 뿐 아니라 `data-href`·`data-url` 같은 속성에 숨은 링크,
 * 영상 요소(video/source/iframe), 사진 요소(img/picture/srcset)까지 함께 줍니다.
 */
object HtmlLinkParser {

    private val URL_ATTRS = listOf("data-href", "data-url", "data-download-url", "data-link", "data-file")

    fun parse(html: String, baseUrl: String): List<RawLink> {
        if (html.isBlank()) return emptyList()
        val doc = runCatching { Jsoup.parse(html, baseUrl) }.getOrNull() ?: return emptyList()
        val found = LinkedHashMap<String, RawLink>()

        fun add(
            href: String?,
            text: String,
            downloadAttr: Boolean = false,
            media: Boolean = false,
            image: Boolean = false,
            embed: Boolean = false,
            adContext: Boolean = false,
        ) {
            if (href.isNullOrBlank()) return
            val resolved = UrlTools.resolve(baseUrl, href) ?: return
            val clean = UrlTools.normalize(UrlTools.unwrap(resolved))
            if (clean.isBlank() || !UrlTools.isHttp(clean)) return
            val label = text.replace(Regex("\\s+"), " ").trim().take(300)
            val existing = found[clean]
            found[clean] = when {
                existing == null -> RawLink(clean, label, downloadAttr, media, image, embed, adContext)
                existing.text.isBlank() && label.isNotBlank() -> existing.copy(text = label)
                else -> existing.copy(
                    downloadAttr = existing.downloadAttr || downloadAttr,
                    media = existing.media || media,
                    image = existing.image || image,
                    embed = existing.embed || embed,
                    adContext = existing.adContext || adContext,
                )
            }
        }

        doc.select("a[href], area[href]").forEach { el ->
            val text = el.text().ifBlank { el.attr("title") }.ifBlank { el.attr("aria-label") }
            add(
                el.attr("href"),
                text,
                downloadAttr = el.hasAttr("download"),
                adContext = inAdContainer(el),
            )
        }

        doc.select(URL_ATTRS.joinToString(", ") { "[$it]" }).forEach { el ->
            URL_ATTRS.forEach { attr ->
                if (el.hasAttr(attr)) {
                    val text = el.text().ifBlank { el.attr("title") }
                    add(el.attr(attr), text, downloadAttr = attr.contains("download"))
                }
            }
        }

        // 영상 요소 — video/source 는 실제 영상, iframe/embed 는 끼워 넣은 화면(주소로 다시 검사)
        doc.select("video[src], video source[src], track[src]").forEach { el ->
            val text = el.attr("title").ifBlank { el.attr("aria-label") }
            add(el.attr("src"), text, media = true)
        }
        doc.select("iframe[src], embed[src]").forEach { el ->
            val text = el.attr("title").ifBlank { el.attr("aria-label") }
            add(
                el.attr("src"),
                text,
                media = true,
                embed = true,
                adContext = inAdContainer(el) || LinkFilter.isAdOrTracking(el.attr("src")),
            )
        }

        // 음원 요소는 동영상이 아니므로 일반 링크로만 둡니다(기타).
        doc.select("audio source[src], audio[src]").forEach { el ->
            val text = el.attr("title").ifBlank { el.attr("aria-label") }
            add(el.attr("src"), text)
        }

        // 사진 요소 — 1x1 추적 픽셀처럼 너무 작은 것은 뺍니다.
        doc.select("img").forEach { el ->
            val width = el.attr("width").takeWhile { it.isDigit() }.toIntOrNull()
            val height = el.attr("height").takeWhile { it.isDigit() }.toIntOrNull()
            if ((width != null && width <= 2) || (height != null && height <= 2)) return@forEach

            val alt = el.attr("alt").ifBlank { el.attr("title") }
            val direct = listOf("src", "data-src", "data-original", "data-lazy-src")
                .firstNotNullOfOrNull { attr -> el.attr(attr).ifBlank { null } }
            val srcset = el.attr("srcset").ifBlank { el.attr("data-srcset") }
            val fromSet = ImageDetector.largestFromSrcset(srcset)

            direct?.let { add(it, alt, image = true) }
            if (fromSet != null && fromSet != direct) add(fromSet, alt, image = true)
        }

        doc.select("picture source").forEach { el ->
            val srcset = el.attr("srcset").ifBlank { el.attr("data-srcset") }
            ImageDetector.largestFromSrcset(srcset)?.let { add(it, el.attr("alt"), image = true) }
            if (srcset.isBlank()) add(el.attr("src"), el.attr("alt"), image = true)
        }

        return found.values.toList()
    }

    /** 광고 슬롯·스폰서 상자 안의 요소인지(class/id 단어·data 속성 기준). */
    private fun inAdContainer(el: org.jsoup.nodes.Element): Boolean {
        var node: org.jsoup.nodes.Element? = el
        var depth = 0
        val tokens = setOf(
            "adsbygoogle", "adslot", "ad-slot", "ad_slot", "ad-banner", "adbanner",
            "advertisement", "advert", "ad-container", "ad_container", "adwrap", "ad-wrap",
            "sponsor", "sponsored", "promoted",
        )
        while (node != null && depth < 6) {
            val words = (node.className() + " " + node.id()).lowercase(java.util.Locale.ROOT)
                .split(Regex("[^a-z0-9_-]+"))
            if (words.any { it in tokens }) return true
            if (node.hasAttr("data-ad") || node.hasAttr("data-ad-slot")) return true
            val aria = node.attr("aria-label").lowercase(java.util.Locale.ROOT)
            if (aria.contains("광고") || aria.contains("advertisement")) return true
            node = node.parent()
            depth++
        }
        return false
    }

    fun title(html: String): String =
        runCatching { Jsoup.parse(html).title() }.getOrDefault("")

    /** 사람이 읽는 본문 앞부분(캡차 안내를 알아보는 데 씁니다). */
    fun textSample(html: String, limit: Int = 2000): String =
        runCatching { Jsoup.parse(html).body()?.text().orEmpty().take(limit) }.getOrDefault("")
}
