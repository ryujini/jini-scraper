package com.jinisoft.jiniscraper.core

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale

/**
 * URL 정리 도구.
 *
 * - 검색엔진이 감싼 링크(`/url?q=...`, `l.php?u=...`, `uddg=...`)를 실제 목적지로 풀어 줍니다.
 * - 상대 경로를 절대 주소로 바꾸고, 추적 파라미터(`utm_*`, `gclid` 등)와 조각(`#...`)을 지웁니다.
 */
object UrlTools {

    /**
     * 주소를 알아보는 데 필요 없는 추적 파라미터.
     *
     * 실제 콘텐츠를 가리키는 파라미터(`id`, `no`, `page`, `wr_id`, `articleId`, `v` …)는
     * 여기에 넣지 않습니다 — 지우면 서로 다른 글이 같은 주소가 되어 버립니다.
     */
    private val TRACKING_PARAMS = setOf(
        "gclid", "gclsrc", "dclid", "gbraid", "wbraid", "gad_source",
        "fbclid", "msclkid", "yclid", "igshid", "twclid", "ttclid",
        "mc_cid", "mc_eid", "mkt_tok", "_ga", "_gl",
        "ref", "referrer", "spm", "scid", "trk", "trk_contact", "trk_msg",
        "cmpid", "campaignid", "adgroupid", "keyword", "matchtype",
        "vero_id", "vero_conv", "oly_anon_id", "oly_enc_id", "s_kwcid",
    )

    private val FULL_URL_PARAMS = listOf(
        "q", "u", "url", "uddg", "target", "dest", "destination", "to",
        "redirect", "redirect_url", "redirect_uri", "link", "href", "r", "out",
    )

    private val REDIRECT_PATHS = Regex(
        "/(url|redirect|redirector|out|outbound|link|links|away|goto|jump|click)" +
            "(\\.php|\\.jsp|\\.asp|\\.aspx|\\.html?)?/?$",
        RegexOption.IGNORE_CASE,
    )

    /** 검색엔진 래핑 URL을 실제 목적지로 풀어 줍니다(여러 겹이면 반복). */
    fun unwrap(raw: String, depth: Int = 0): String {
        val value = raw.trim()
        if (value.isEmpty() || depth > 6) return value

        val withScheme = when {
            value.startsWith("//") -> "https:$value"
            else -> value
        }
        val uri = runCatching { URI(withScheme) }.getOrNull() ?: return value
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return value
        if (scheme != "http" && scheme != "https") return value

        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        val path = uri.path.orEmpty()
        val query = queryMap(uri.rawQuery)

        val inner: String = when {
            isGoogleHost(host) && path.startsWith("/url") -> query["q"] ?: query["url"]
            // 구글 AMP 결과 카드: /amp/s/example.com/기사 → 실제 기사 주소
            isGoogleHost(host) && path.startsWith("/amp/s/") -> {
                val rest = path.removePrefix("/amp/s/")
                val withQuery = if (uri.rawQuery.isNullOrBlank()) rest else "$rest?${uri.rawQuery}"
                "https://$withQuery"
            }
            host.endsWith("facebook.com") && path.endsWith("/l.php") -> query["u"]
            host.endsWith("duckduckgo.com") && path.startsWith("/l/") -> query["uddg"]
            host.endsWith("bing.com") && path.startsWith("/ck/a") -> decodeBingTarget(query["u"])
            host.endsWith("googleadservices.com") || isGoogleHost(host) && path.startsWith("/aclk") -> null
            REDIRECT_PATHS.matches(path) || path.contains("redirect") -> {
                FULL_URL_PARAMS.firstNotNullOfOrNull { key ->
                    query[key]?.takeIf { looksLikeUrl(it) }
                }
            }
            else -> null
        } ?: return value

        val decoded = runCatching { URLDecoder.decode(inner, "UTF-8") }.getOrDefault(inner)
        val candidate = decoded.trim()
        return if (looksLikeUrl(candidate) && candidate != value) unwrap(candidate, depth + 1) else value
    }

    /** 상대 경로를 절대 주소로. http(s)가 아니면 null. */
    fun resolve(base: String, href: String): String? {
        val raw = href.trim()
        if (raw.isEmpty()) return null
        val lower = raw.lowercase(Locale.ROOT)
        if (lower.startsWith("mailto:") || lower.startsWith("tel:") ||
            lower.startsWith("javascript:") || lower.startsWith("data:") ||
            lower == "#" || lower.startsWith("#")
        ) {
            return null
        }
        val absolute = runCatching { URI(base).resolve(raw).toString() }.getOrNull() ?: return null
        return absolute.takeIf { isHttp(it) }
    }

    /**
     * 비교·중복 제거용으로 정리한 URL.
     *
     * - 호스트는 소문자, 끝점(`.`) 제거
     * - 조각(`#...`) 제거
     * - 기본 포트(`:80`·`:443`) 제거 — 다른 포트는 그대로 둡니다
     * - 경로는 빈 값을 `/` 로, 끝 슬래시는 하나로 통일(`/board/` = `/board`)
     * - 추적 파라미터만 제거하고, 콘텐츠 식별 파라미터는 그대로 둡니다
     * - 인코딩은 원문 그대로 유지해 `+`·`%2F` 같은 값이 바뀌지 않게 합니다
     * - `http` 와 `https` 는 서로 다른 페이지일 수 있으므로 구분합니다
     */
    fun normalize(url: String): String {
        val trimmed = url.trim()
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return trimmed
        val scheme = (uri.scheme ?: "https").lowercase(Locale.ROOT)
        val host = uri.host?.lowercase(Locale.ROOT)?.removeSuffix(".") ?: return trimmed
        if (host.isEmpty()) return trimmed
        val port = when {
            uri.port == -1 -> ""
            (scheme == "http" && uri.port == 80) || (scheme == "https" && uri.port == 443) -> ""
            else -> ":${uri.port}"
        }
        val path = normalizePath(uri.rawPath ?: uri.path.orEmpty())
        val kept = queryPairs(uri.rawQuery)
            .filterNot { (key, _) -> isTrackingParam(key) }
        val query = if (kept.isEmpty()) "" else
            "?" + kept.joinToString("&") { (k, v) -> if (v.isEmpty()) encode(k) else "${encode(k)}=${encode(v)}" }
        return "$scheme://$host$port$path$query"
    }

    /** 빈 경로는 `/`, 끝 슬래시는 하나로 정리합니다(루트 `/` 는 그대로). */
    private fun normalizePath(rawPath: String): String {
        var path = rawPath.ifBlank { "/" }
        if (!path.startsWith("/")) path = "/$path"
        while (path.length > 1 && path.endsWith("/")) path = path.dropLast(1)
        return path
    }

    fun host(url: String): String =
        runCatching { URI(url).host?.lowercase(Locale.ROOT).orEmpty() }.getOrDefault("")

    fun isHttp(url: String): Boolean {
        val lower = url.trim().lowercase(Locale.ROOT)
        return lower.startsWith("http://") || lower.startsWith("https://")
    }

    fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    fun looksLikeUrl(value: String): Boolean {
        val lower = value.trim().lowercase(Locale.ROOT)
        return lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("//")
    }

    fun isGoogleHost(host: String): Boolean =
        host == "google.com" || host.matches(Regex("(www\\.)?google\\.[a-z.]+"))

    private fun isTrackingParam(key: String): Boolean {
        val k = key.lowercase(Locale.ROOT)
        return k.startsWith("utm_") || k in TRACKING_PARAMS
    }

    private fun queryMap(rawQuery: String?): Map<String, String> =
        queryPairs(rawQuery).associate { (k, v) -> k to v }

    private fun queryPairs(rawQuery: String?): List<Pair<String, String>> {
        if (rawQuery.isNullOrBlank()) return emptyList()
        return rawQuery.split("&").mapNotNull { part ->
            if (part.isBlank()) return@mapNotNull null
            val idx = part.indexOf('=')
            if (idx < 0) decode(part) to "" else decode(part.substring(0, idx)) to decode(part.substring(idx + 1))
        }
    }

    private fun decode(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)

    /** Bing 의 `/ck/a?...&u=a1<base64url>` 목적지. */
    private fun decodeBingTarget(value: String?): String? {
        if (value == null || !value.startsWith("a1")) return value
        val encoded = value.substring(2)
        val padded = encoded + "=".repeat((4 - encoded.length % 4) % 4)
        return runCatching {
            val bytes = java.util.Base64.getUrlDecoder().decode(padded)
            String(bytes, Charsets.UTF_8)
        }.getOrNull()
    }
}
