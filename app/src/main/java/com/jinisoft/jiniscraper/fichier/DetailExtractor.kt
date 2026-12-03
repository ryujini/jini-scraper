package com.jinisoft.jiniscraper.fichier

import com.jinisoft.jiniscraper.core.PageContent
import com.jinisoft.jiniscraper.core.UrlTools
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

/**
 * 상세 페이지 하나에서 `1fichier` 주소와, 1fichier 로 이어지는 경유 페이지 주소를 뽑습니다.
 *
 * - 본문에 그대로 적힌 1fichier 링크
 * - 'Link Download' 접힌 영역(`data-payload`, Base64) 안의 링크
 * - `downloadgameps3.net/archives/…`, `filecrypt.cc/Container/…` 같은 경유 페이지
 *
 * 광고 배너, 가이드/도구 링크(`guide-download-game`), SNS 링크는 넣지 않습니다.
 */
object DetailExtractor {

    data class Result(
        val links: List<FichierLink> = emptyList(),
        val intermediates: List<String> = emptyList(),
        val payloadCount: Int = 0,
        val anchorCount: Int = 0,
    )

    private val PLAIN_URL = Regex("""https?://[^\s"'<>\\]+""", RegexOption.IGNORE_CASE)
    private val ENTITY_AMP = Regex("&amp;", RegexOption.IGNORE_CASE)

    fun extract(page: PageContent): Result {
        val base = page.finalUrl.ifBlank { "https://" + (FichierLinks.hostOf(page.finalUrl)) }
        val anchors = ArrayList<Pair<String, String>>()
        var payloadCount = 0

        val html = page.html
        if (!html.isNullOrBlank()) {
            val doc = runCatching { Jsoup.parse(html, base) }.getOrNull()
            doc?.let { collect(it, anchors) }

            // 접힌 다운로드 영역(Base64) 안의 링크 — 이 사이트에서 1fichier 주소가 숨는 곳입니다.
            SecurePayload.fragments(html).forEach { fragment ->
                payloadCount++
                val payloadDoc = runCatching { Jsoup.parse(fragment, base) }.getOrNull()
                payloadDoc?.let { collect(it, anchors) }
                PLAIN_URL.findAll(fragment).forEach { match -> anchors += "" to match.value }
            }
            PLAIN_URL.findAll(html).forEach { match -> anchors += "" to match.value }
        }

        // 동적(WebView)으로 읽은 경우: 렌더링된 링크 목록.
        page.links?.forEach { link -> anchors += link.text to link.url }

        return classify(anchors, payloadCount)
    }

    /** HTML 문자열만 있을 때(테스트·경유 페이지) 바로 뽑습니다. */
    fun extractFromHtml(html: String, baseUrl: String): Result =
        extract(PageContent(finalUrl = baseUrl, html = html))

    private fun collect(doc: Document, out: MutableList<Pair<String, String>>) {
        doc.select("a[href]").forEach { anchor ->
            val href = anchor.attr("href").trim()
            if (!href.startsWith("http", ignoreCase = true) && !href.startsWith("//")) return@forEach
            val url = if (href.startsWith("//")) "https:$href" else href
            out += labelOf(anchor) to url
        }
    }

    private val GENERIC_LABELS = setOf(
        "1file", "1 file", "1fichier", "1 fichier", "download", "downloads",
        "다운로드", "link", "links", "mirror", "here", "click", "get",
    )

    /**
     * 링크 이름. `1File`·`Download` 처럼 짧은 이름뿐이면 같은 문단 글을 이름으로 씁니다
     * (예: `Game (v01.000.000) : Akia – Rootz …`).
     */
    private fun labelOf(anchor: org.jsoup.nodes.Element): String {
        val own = anchor.text().replace(Regex("\\s+"), " ").trim()
        val generic = own.lowercase() in GENERIC_LABELS
        if (own.isNotBlank() && !generic && !own.startsWith("http") && own.length > 3) return own
        val parent = anchor.parent()?.text()?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        val cleaned = parent.replace(own, "").trim().trimEnd(':').trim()
        val cleanedUsable = cleaned.length in 2..120 && !cleaned.contains("http", ignoreCase = true)
        val ownUsable = own.isNotBlank() && !own.contains("http", ignoreCase = true)
        return when {
            cleanedUsable -> cleaned
            ownUsable -> own
            else -> ""
        }
    }

    private fun classify(anchors: List<Pair<String, String>>, payloadCount: Int): Result {
        val links = LinkedHashMap<String, FichierLink>()
        val intermediates = LinkedHashSet<String>()

        for ((text, raw) in anchors) {
            val url = cleanUrl(raw)
            if (!url.startsWith("http", ignoreCase = true)) continue

            val fichier = FichierLinks.normalizeFichier(url)
            if (fichier != null) {
                val label = text.trim()
                val existing = links[fichier]
                links[fichier] = when {
                    existing == null -> FichierLink(fichier, label)
                    existing.label.isBlank() && label.isNotBlank() -> existing.copy(label = label)
                    else -> existing
                }
                continue
            }

            if (FichierLinks.isIntermediate(url)) {
                intermediates += url
            }
        }

        return Result(
            links = links.values.toList(),
            intermediates = intermediates.toList(),
            payloadCount = payloadCount,
            anchorCount = anchors.size,
        )
    }

    private fun cleanUrl(raw: String): String {
        val decoded = ENTITY_AMP.replace(raw.trim(), "&")
        val resolved = if (decoded.startsWith("//")) "https:$decoded" else decoded
        return UrlTools.unwrap(resolved)
    }
}
