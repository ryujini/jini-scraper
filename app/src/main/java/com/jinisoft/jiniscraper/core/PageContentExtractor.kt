package com.jinisoft.jiniscraper.core

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.util.Locale

/**
 * 페이지 하나에서 '링크' 말고도 글·메타 정보를 뽑아냅니다(정적 HTML).
 *
 * - 제목, 메타 description, 본문(header/footer/nav/광고/script/style/noscript 제외),
 *   작성자, 게시일, 주요 헤딩(h1~h3), canonical
 * - 사진: `img src`, `srcset`, `picture source`, `data-src`, `data-original`,
 *   `og:image`, CSS `background-image`
 * - 동영상: `video src`, `video source`, `poster`, `og:video`, iframe 임베드 주소
 * - 파일: PDF·문서·압축 등 다운로드 주소
 *
 * WebView 쪽(동적)은 같은 항목을 `COLLECT_SCRIPT` 로 뽑고, 이 객체는 정적 HTML 담당입니다.
 */
object PageContentExtractor {

    private val REMOVE_SELECTORS = listOf(
        "script", "style", "noscript", "template", "svg", "canvas", "form",
        "nav", "header", "footer", "aside", "iframe",
        "[role=navigation]", "[role=banner]", "[role=contentinfo]", "[role=complementary]",
        "[aria-hidden=true]", "[hidden]",
    )

    /** 광고·메뉴 상자로 확실한 class/id 단어. */
    private val AD_CONTAINER_TOKENS = setOf(
        "adsbygoogle", "adslot", "ad-slot", "ad_slot", "adslot", "ad-banner", "adbanner",
        "advertisement", "advertisements", "advert", "ad-container", "ad_container",
        "adwrap", "ad-wrap", "ad_wrap", "sponsor", "sponsored", "promoted",
    )

    /** 본문일 가능성이 큰 컨테이너. */
    private val CONTENT_SELECTORS = listOf(
        "article", "main", "[role=main]",
        "#content", "#main", "#article", "#container",
        ".article", ".post", ".entry-content", ".content", ".board-view", ".view_content",
    )

    data class PageMeta(
        val title: String = "",
        val description: String = "",
        val content: String = "",
        val author: String = "",
        val publishedAt: String = "",
        val headings: List<String> = emptyList(),
        val images: List<String> = emptyList(),
        val videos: List<String> = emptyList(),
        val files: List<String> = emptyList(),
        val canonicalUrl: String = "",
    )

    /** 정적 HTML 을 읽어 [PageContent] 의 글·메타 항목을 채웁니다. */
    fun enrich(page: PageContent): PageContent {
        val html = page.html.orEmpty()
        if (html.isBlank()) return page
        val meta = extract(html, page.finalUrl)
        return page.copy(
            title = page.title.ifBlank { meta.title },
            description = meta.description,
            content = meta.content,
            author = meta.author,
            publishedAt = meta.publishedAt,
            headings = meta.headings,
            images = meta.images,
            videos = meta.videos,
            files = meta.files,
            canonicalUrl = meta.canonicalUrl,
        )
    }

    fun extract(html: String, baseUrl: String): PageMeta {
        val doc = runCatching { Jsoup.parse(html, baseUrl) }.getOrNull()
            ?: return PageMeta()
        val jsonLd = readJsonLd(doc)

        val title = firstOf(
            doc.selectFirst("meta[property=og:title]")?.attr("content"),
            doc.title(),
            doc.selectFirst("h1")?.text(),
        )

        val description = firstOf(
            doc.selectFirst("meta[name=description]")?.attr("content"),
            doc.selectFirst("meta[property=og:description]")?.attr("content"),
            doc.selectFirst("meta[name=twitter:description]")?.attr("content"),
        )

        val author = firstOf(
            doc.selectFirst("meta[name=author]")?.attr("content"),
            doc.selectFirst("meta[property=article:author]")?.attr("content"),
            doc.selectFirst("[rel=author]")?.text(),
            doc.selectFirst("[itemprop=author]")?.text(),
            jsonLd.author,
        )

        val publishedAt = firstOf(
            doc.selectFirst("meta[property=article:published_time]")?.attr("content"),
            doc.selectFirst("meta[name=pubdate]")?.attr("content"),
            doc.selectFirst("meta[name=date]")?.attr("content"),
            doc.selectFirst("[itemprop=datePublished]")?.attr("content").orEmpty()
                .ifBlank { doc.selectFirst("[itemprop=datePublished]")?.attr("datetime") },
            doc.selectFirst("time[datetime]")?.attr("datetime"),
            jsonLd.datePublished,
        )

        val canonical = doc.selectFirst("link[rel=canonical]")?.attr("href")
            ?.let { UrlTools.resolve(baseUrl, it) }

        val headings = doc.select("h1, h2, h3")
            .map { it.text().trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(40)

        val images = LinkedHashSet<String>()
        fun addImage(raw: String?) {
            val value = raw?.trim().orEmpty()
            if (value.isEmpty()) return
            val resolved = UrlTools.resolve(baseUrl, value) ?: return
            val clean = UrlTools.normalize(UrlTools.unwrap(resolved))
            if (!UrlTools.isHttp(clean)) return
            if (ImageDetector.isNoise(clean)) return
            if (LinkFilter.isAdOrTracking(clean)) return
            if (!ImageDetector.isImageUrl(clean)) return
            if (images.size < 300) images += clean
        }

        listOf(
            "meta[property=og:image]", "meta[property=og:image:url]",
            "meta[property=og:image:secure_url]", "meta[name=twitter:image]",
            "meta[itemprop=image]",
        ).forEach { selector ->
            doc.select(selector).forEach { addImage(it.attr("content")) }
        }
        doc.selectFirst("link[rel=image_src]")?.let { addImage(it.attr("href")) }

        doc.select("img").forEach { img ->
            val width = img.attr("width").takeWhile { it.isDigit() }.toIntOrNull()
            val height = img.attr("height").takeWhile { it.isDigit() }.toIntOrNull()
            if ((width != null && width <= 2) || (height != null && height <= 2)) return@forEach
            listOf("src", "data-src", "data-original", "data-lazy-src").forEach { attr ->
                addImage(img.attr(attr))
            }
            val srcset = img.attr("srcset").ifBlank { img.attr("data-srcset") }
            addImage(ImageDetector.largestFromSrcset(srcset))
            addImage(img.attr("data-bg"))
        }
        doc.select("picture source").forEach { source ->
            addImage(ImageDetector.largestFromSrcset(source.attr("srcset")))
            addImage(source.attr("src"))
        }
        // CSS background-image — 인라인 style 이 있는 요소만 봅니다(전체 계산은 너무 무겁습니다).
        doc.select("[style*=background], [data-bg], [data-background-image]").take(300).forEach { el ->
            val style = el.attr("style")
            Regex("url\\((['\"]?)([^)'\"]+)\\1\\)", RegexOption.IGNORE_CASE)
                .findAll(style).forEach { match -> addImage(match.groupValues[2]) }
            addImage(el.attr("data-bg"))
            addImage(el.attr("data-background-image"))
        }

        val videos = LinkedHashSet<String>()
        fun addVideo(raw: String?) {
            val value = raw?.trim().orEmpty()
            if (value.isEmpty()) return
            val resolved = UrlTools.resolve(baseUrl, value) ?: return
            val clean = UrlTools.normalize(UrlTools.unwrap(resolved))
            if (!UrlTools.isHttp(clean)) return
            if (LinkFilter.isAdOrTracking(clean)) return
            if (videos.size < 100) videos += clean
        }
        listOf(
            "meta[property=og:video]", "meta[property=og:video:url]",
            "meta[property=og:video:secure_url]", "meta[name=twitter:player]",
        ).forEach { selector ->
            doc.select(selector).forEach { addVideo(it.attr("content")) }
        }
        doc.select("video[src]").forEach { addVideo(it.attr("src")) }
        doc.select("video source[src]").forEach { addVideo(it.attr("src")) }
        doc.select("video[poster]").forEach { addImage(it.attr("poster")) }
        doc.select("iframe[src], embed[src]").forEach { el ->
            val src = el.attr("src")
            if (isEmbedLike(src)) addVideo(src)
        }

        // 파일 — 링크로도 남지만, 페이지 단위 저장에도 함께 적습니다.
        val files = HtmlLinkParser.parse(html, baseUrl)
            .filter { !it.image && !it.media && DownloadDetector.isDownloadLink(it) }
            .map { UrlTools.normalize(UrlTools.unwrap(UrlTools.resolve(baseUrl, it.url) ?: it.url)) }
            .filter { UrlTools.isHttp(it) }
            .distinct()
            .take(200)

        val content = extractContent(doc)

        return PageMeta(
            title = title.trim().take(300),
            description = description.trim().take(1000),
            content = content,
            author = author.trim().take(200),
            publishedAt = publishedAt.trim().take(100),
            headings = headings,
            images = images.toList(),
            videos = videos.toList(),
            files = files,
            canonicalUrl = canonical ?: baseUrl,
        )
    }

    /** header/footer/nav/광고/script/style/noscript 를 뺀 본문 텍스트. */
    fun extractContent(doc: Document): String {
        val copy = doc.clone()
        REMOVE_SELECTORS.forEach { selector -> runCatching { copy.select(selector).remove() } }
        copy.select("[class], [id]").forEach { el ->
            val words = (el.className() + " " + el.id()).lowercase(Locale.ROOT)
                .split(Regex("[^a-z0-9_-]+"))
            if (words.any { it in AD_CONTAINER_TOKENS }) el.remove()
        }
        val container = CONTENT_SELECTORS.firstNotNullOfOrNull { selector ->
            copy.selectFirst(selector)?.takeIf { it.text().length >= 200 }
        } ?: copy.body()
        val text = container?.text().orEmpty()
            .replace(Regex("\\s+"), " ")
            .trim()
        return text.take(MAX_CONTENT_CHARS)
    }

    /** iframe 주소가 '끼워 넣은 재생 화면' 모양인지(지도·결제 위젯과 구분). */
    fun isEmbedLike(raw: String): Boolean {
        if (raw.isBlank()) return false
        if (VideoDetector.isVideoUrl(raw)) return true
        val lower = raw.lowercase(Locale.ROOT)
        return listOf("/embed/", "/player/", "/video/", "player.", "embed.").any { lower.contains(it) }
    }

    private fun readJsonLd(doc: Document): JsonLd {
        val text = doc.select("script[type=application/ld+json]").joinToString(" ") { it.data() }
        if (text.isBlank()) return JsonLd()
        fun find(key: String): String? = Regex("\"$key\"\\s*:\\s*\"([^\"]+)\"")
            .find(text)?.groupValues?.getOrNull(1)
        val author = Regex("\"author\"\\s*:\\s*\\{[^}]*\"name\"\\s*:\\s*\"([^\"]+)\"")
            .find(text)?.groupValues?.getOrNull(1)
        return JsonLd(
            author = author.orEmpty(),
            datePublished = find("datePublished").orEmpty(),
        )
    }

    private fun firstOf(vararg values: String?): String =
        values.firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()

    private data class JsonLd(val author: String = "", val datePublished: String = "")

    private const val MAX_CONTENT_CHARS = 60_000
}
