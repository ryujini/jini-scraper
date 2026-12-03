package com.jinisoft.jiniscraper.fichier

import com.jinisoft.jiniscraper.core.PageContent
import com.jinisoft.jiniscraper.core.UrlTools
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

/**
 * 상세 페이지 하나에서 `1fichier` 주소와, 1fichier 로 이어지는 경유 페이지 주소를 뽑습니다.
 *
 * 이 사이트는 `Link Download` 접힌 영역(`div.secure-data[data-payload]`, Base64)마다
 * **코드·지역 제목**(`CUSA57767 – USA`, `PPSA16817 – USA`)과 **버전 설명**(`Game + Update 1.01 (7.00+) :`),
 * 그리고 **지원 언어**(`Voice : …`, `Screen Languages : …`)를 함께 적어 둡니다.
 * 그래서 접힌 영역을 **그 자리에서** 풀어 문단 순서를 그대로 따라가며
 *
 * 1. 제목 문단을 만나면 새 묶음을 열고,
 * 2. 링크마다 바로 앞 버전 설명을 이름으로,
 * 3. 같은 묶음의 언어 줄을 지원 언어로 붙입니다.
 *
 * 광고 배너, 가이드/도구 링크(`guide-download-game`), SNS 링크는 넣지 않습니다.
 */
object DetailExtractor {

    /** 경유 페이지로 넘길 때 함께 들고 갈 문맥(묶음 제목·버전 설명). */
    data class Seed(
        val url: String,
        val heading: String = "",
        val label: String = "",
    )

    data class Result(
        val links: List<FichierLink> = emptyList(),
        val seeds: List<Seed> = emptyList(),
        /** 글 전체에 해당하는 지원 언어(묶음 밖 표의 LANGUAGE 등). */
        val languages: String = "",
        val payloadCount: Int = 0,
        val anchorCount: Int = 0,
    ) {
        /** 따라가 볼 경유 페이지 주소만. */
        val intermediates: List<String> get() = seeds.map { it.url }
    }

    private val PLAIN_URL = Regex("""https?://[^\s"'<>\\]+""", RegexOption.IGNORE_CASE)
    private val ENTITY_AMP = Regex("&amp;", RegexOption.IGNORE_CASE)

    /** `CUSA57767 – USA`, `PPSA08330 - EUR` 같은 코드·지역 제목. */
    private val CODE_HEADING = Regex(
        """^([A-Z]{4}\d{5})\s*[–—\-~]\s*([A-Za-z][A-Za-z ()/]{0,20})$""",
    )
    private val CODE_ONLY = Regex(
        """^([A-Z]{4}\d{5})(?:\s*[\(\[]\s*([A-Za-z][A-Za-z ()/]{0,20})\s*[\)\]])?$""",
    )
    private val REGION_LINE = Regex("""^REGION\s*:\s*([A-Za-z ]{2,20})$""", RegexOption.IGNORE_CASE)

    /** 지원 언어 줄(`Voice : …`, `Audio (Base Game) : …`, `Screen Languages: …`). */
    private val LANGUAGE_LINE = Regex(
        """^(voices?|audio|audio languages?|screen languages?|subtitles?|text|language|languages)\b[^:]{0,40}:""",
        RegexOption.IGNORE_CASE,
    )

    /** 링크 자체 이름이 아니라 미러 이름일 뿐인 글자들. */
    private val MIRROR_LABELS = setOf(
        "akia", "akiafile", "1file", "1fichier", "1 fichier", "filek", "rootz", "data",
        "viki", "download", "downloads", "dl", "mirror", "here", "link", "links", "get",
        "click", "다운로드",
    )

    /** 글자만 있는 문단 요소 — div 안의 div 를 겹쳐 읽지 않도록 잎 요소만 봅니다. */
    private val TEXT_TAGS = setOf(
        "p", "li", "td", "th", "h1", "h2", "h3", "h4", "h5", "h6",
        "div", "span", "strong", "b", "dd", "dt", "pre", "blockquote", "em", "font",
    )

    fun extract(page: PageContent): Result {
        val base = page.finalUrl.ifBlank { "https://" + (FichierLinks.hostOf(page.finalUrl)) }
        val links = LinkedHashMap<String, FichierLink>()
        val seeds = LinkedHashMap<String, Seed>()
        val pageLanguages = LinkedHashSet<String>()
        var payloadCount = 0
        var anchorCount = 0

        val html = page.html
        val doc = html?.takeIf { it.isNotBlank() }
            ?.let { runCatching { Jsoup.parse(it, base) }.getOrNull() }
        if (!html.isNullOrBlank()) {
            if (doc != null) {
                // 접힌 다운로드 영역(Base64)을 그 자리에서 풀어, 본문과 순서를 맞춰 읽습니다.
                doc.select("[data-payload]").forEach { element ->
                    val decoded = SecurePayload.decode(element.attr("data-payload"))
                    if (decoded != null) {
                        payloadCount++
                        runCatching { element.html(decoded) }
                    }
                }
                // 구조가 달라 문서에서 못 찾은 접힌 영역은 따로 풀어 읽습니다.
                if (payloadCount == 0) {
                    SecurePayload.fragments(html).forEach { fragment ->
                        payloadCount++
                        runCatching { Jsoup.parse(fragment, base) }.getOrNull()?.let { fragmentDoc ->
                            anchorCount += scan(fragmentDoc, links, seeds, pageLanguages)
                        }
                    }
                }
                anchorCount += scan(doc, links, seeds, pageLanguages)
                tableLanguages(doc).forEach { pageLanguages += it }

                // 스크립트·JSON 안에만 적힌 주소까지 마저 줍습니다(이름·묶음은 없음).
                PLAIN_URL.findAll(html).forEach { match ->
                    val url = cleanUrl(match.value)
                    if (url.startsWith("http", ignoreCase = true)) {
                        addFichier(links, url, label = "", group = "", languages = "")
                        if (FichierLinks.isIntermediate(url)) seeds.putIfAbsent(url, Seed(url))
                        anchorCount++
                    }
                }
            }
        }

        // 동적(WebView)으로 읽은 경우: 렌더링된 링크 목록.
        page.links?.forEach { link ->
            val url = cleanUrl(link.url)
            if (url.startsWith("http", ignoreCase = true)) {
                addFichier(links, url, label = normalize(link.text), group = "", languages = "")
                if (FichierLinks.isIntermediate(url)) seeds.putIfAbsent(url, Seed(url))
                anchorCount++
            }
        }

        val languages = pageLanguages.joinToString("\n")
        val resultLinks = links.values.map { link ->
            if (link.languages.isBlank() && languages.isNotBlank() && link.group.isBlank()) {
                link.copy(languages = languages)
            } else {
                link
            }
        }
        return Result(
            links = resultLinks,
            seeds = seeds.values.toList(),
            languages = languages,
            payloadCount = payloadCount,
            anchorCount = anchorCount,
        )
    }

    /** HTML 문자열만 있을 때(테스트·경유 페이지) 바로 뽑습니다. */
    fun extractFromHtml(html: String, baseUrl: String): Result =
        extract(PageContent(finalUrl = baseUrl, html = html))

    // ── 본문 읽기 ─────────────────────────────────────────────────────────

    /** 한 묶음(코드·지역 제목)에 속한 링크·언어를 모으는 그릇. */
    private class Section(val heading: String) {
        val languages = LinkedHashSet<String>()
        val linkUrls = ArrayList<String>()
        val seedUrls = ArrayList<String>()
    }

    /**
     * 문서를 문단 순서대로 훑어 링크·경유 페이지·언어를 모읍니다.
     *
     * @return 확인한 링크(anchor) 수
     */
    private fun scan(
        doc: Document,
        links: MutableMap<String, FichierLink>,
        seeds: MutableMap<String, Seed>,
        pageLanguages: MutableSet<String>,
    ): Int {
        var anchors = 0
        val sections = ArrayList<Section>()
        var section = Section("").also { sections += it }

        for (element in doc.getAllElements()) {
            if (element.tagName() !in TEXT_TAGS) continue
            if (element.children().any { it.tagName() in TEXT_TAGS }) continue
            val text = normalize(element.text())
            if (text.isEmpty()) continue

            val heading = headingOf(text)
            if (heading != null) {
                section = Section(heading).also { sections += it }
                continue
            }

            val hasAnchor = element.selectFirst("a[href]") != null
            if (!hasAnchor && LANGUAGE_LINE.containsMatchIn(text)) {
                normalizeLanguage(text).takeIf { it.isNotBlank() }?.let {
                    section.languages += it
                    // 제목(묶음) 밖에 적힌 언어만 글 전체 언어로 봅니다.
                    if (section.heading.isBlank()) pageLanguages += it
                }
                continue
            }

            if (!hasAnchor) continue

            val label = labelFor(element)
            element.select("a[href]").forEach { anchor ->
                val href = anchor.attr("href").trim()
                if (!href.startsWith("http", ignoreCase = true) && !href.startsWith("//")) return@forEach
                val raw = if (href.startsWith("//")) "https:$href" else href
                val url = cleanUrl(raw)
                if (!url.startsWith("http", ignoreCase = true)) return@forEach
                anchors++

                val own = normalize(anchor.text())
                val linkLabel = label.ifBlank { if (looksLikeUrl(own)) "" else own }
                if (addFichier(links, url, linkLabel, section.heading, "")) {
                    section.linkUrls += url
                }
                if (FichierLinks.isIntermediate(url) && !isGuideLabel(linkLabel)) {
                    val seed = Seed(url, section.heading, linkLabel)
                    seeds.putIfAbsent(url, seed)
                    section.seedUrls += url
                }
            }
        }

        // 언어 줄이 링크 뒤에 오는 경우가 많아, 묶음이 끝난 뒤에 붙입니다.
        for (part in sections) {
            val languages = part.languages.joinToString("\n")
            if (languages.isBlank()) continue
            for (url in part.linkUrls) {
                val link = links[url] ?: continue
                if (link.languages.isBlank()) links[url] = link.copy(languages = languages)
            }
        }
        return anchors
    }

    /** 1fichier 주소면 목록에 넣고 true. */
    private fun addFichier(
        links: MutableMap<String, FichierLink>,
        url: String,
        label: String,
        group: String,
        languages: String,
    ): Boolean {
        val fichier = FichierLinks.normalizeFichier(url) ?: return false
        val existing = links[fichier]
        links[fichier] = when {
            existing == null -> FichierLink(fichier, label, group = group, languages = languages)
            else -> existing.copy(
                label = existing.label.ifBlank { label },
                group = existing.group.ifBlank { group },
                languages = existing.languages.ifBlank { languages },
            )
        }
        return true
    }

    /** 코드·지역 제목 문단이면 다듬은 제목(`CUSA57767 – USA`)을 돌려줍니다. */
    fun headingOf(text: String): String? {
        val trimmed = normalize(text)
        CODE_HEADING.matchEntire(trimmed)?.let { match ->
            val code = match.groupValues[1]
            val region = match.groupValues[2].trim().trim('(', ')').uppercase()
            if (region.isNotEmpty()) return "$code – $region"
        }
        CODE_ONLY.matchEntire(trimmed)?.let { match ->
            val code = match.groupValues[1]
            val region = match.groupValues[2].trim().uppercase()
            return if (region.isEmpty()) code else "$code – $region"
        }
        REGION_LINE.matchEntire(trimmed)?.let { match ->
            val region = match.groupValues[1].trim().uppercase()
            if (region.isNotEmpty()) return "REGION: $region"
        }
        return null
    }

    /**
     * 링크 이름. `1File`·`Akia` 처럼 미러 이름뿐이면 같은 문단 앞부분(`Game + Update 1.01 (7.00+)`)을
     * 이름으로 씁니다.
     */
    private fun labelFor(block: Element): String {
        val text = normalize(block.text())
        val firstAnchor = block.selectFirst("a[href]")
        val own = normalize(firstAnchor?.text().orEmpty())
        val cleaned = cleanLabel(text)
        val prefix = if (cleaned.contains(':')) cleanLabel(cleaned.substringBefore(':')) else ""
        val prefixUsable = prefix.length in 2..160 && !looksLikeUrl(prefix)
        if (prefixUsable) return prefix

        val ownGeneric = own.isEmpty() || own.length <= 3 ||
            own.lowercase() in MIRROR_LABELS || looksLikeUrl(own)
        if (!ownGeneric) return own
        if (looksLikeUrl(own)) return ""

        val rest = cleanLabel(cleaned.replace(own, ""))
        return if (rest.length in 2..160 && !looksLikeUrl(rest)) rest else own
    }

    private fun looksLikeUrl(text: String): Boolean =
        text.contains("http", ignoreCase = true) || text.contains("://") ||
            Regex("""^[\w.-]+\.[a-z]{2,}(/|$)""", RegexOption.IGNORE_CASE).containsMatchIn(text.trim())

    /** 안내(가이드)·도구 링크는 경유 페이지로 따라가지 않습니다. */
    private fun isGuideLabel(text: String): Boolean {
        val lower = text.lowercase()
        return lower.contains("guide") || lower.contains("tutorial") || lower.contains("tool download")
    }

    /** 표의 `LANGUAGE` 행·열에서 지원 언어를 뽑습니다. */
    private fun tableLanguages(doc: Document): List<String> {
        val values = LinkedHashSet<String>()
        doc.select("table").forEach { table ->
            var column = -1
            table.select("tr").forEach { row ->
                val cells = row.select("td, th").map { normalize(it.text()) }
                if (column < 0) {
                    column = cells.indexOfFirst { it.equals("language", true) || it.equals("languages", true) }
                }
                if (column < 0) return@forEach
                val after = cells.drop(column + 1).filter { it.isNotBlank() && !isLanguageLabel(it) }
                val value = after.firstOrNull()
                    ?: cells.getOrNull(column)?.takeIf { it.isNotBlank() && !isLanguageLabel(it) }
                if (value != null && value.length in 2..300 && !value.contains("http", ignoreCase = true) &&
                    LANGUAGE_NAMES.any { value.contains(it, ignoreCase = true) }
                ) {
                    values += value
                }
            }
        }
        // 다른 줄에 이미 들어 있는 짧은 값은 두 번 적지 않습니다.
        val kept = values.filter { value -> values.none { other -> other !== value && other.contains(value) } }
        return kept.map { "Language: $it" }
    }

    private fun isLanguageLabel(text: String): Boolean =
        text.equals("language", true) || text.equals("languages", true) || text.equals("langue", true)

    /** 표의 LANGUAGE 옆 값이 정말 언어 목록인지 가려내는 데 쓰는 이름들. */
    private val LANGUAGE_NAMES = listOf(
        "english", "korean", "japanese", "french", "german", "spanish", "italian",
        "portuguese", "russian", "chinese", "arabic", "polish", "greek", "turkish",
        "dutch", "czech", "hungarian", "croatian", "thai", "vietnamese", "multi",
    )

    private fun normalizeLanguage(text: String): String =
        normalize(text)
            .replace(Regex("\\s+:"), ":")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun normalize(text: String): String =
        text.replace('\u00A0', ' ').replace(Regex("\\s+"), " ").trim()

    private fun cleanLabel(text: String): String =
        normalize(text).trim().trimEnd(':', '-', '–', '—', '|').trim()

    private fun cleanUrl(raw: String): String {
        val decoded = ENTITY_AMP.replace(raw.trim(), "&")
        val resolved = if (decoded.startsWith("//")) "https:$decoded" else decoded
        return UrlTools.unwrap(resolved)
    }
}
