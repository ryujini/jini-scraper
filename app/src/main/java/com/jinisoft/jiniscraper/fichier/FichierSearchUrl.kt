package com.jinisoft.jiniscraper.fichier

import java.net.URLEncoder

/**
 * 주소 + 검색어를 사이트 검색 주소로 조합합니다.
 *
 * - `https://dlpsgame.com/` + `God of war` → `https://dlpsgame.com/?s=God+of+war`
 * - `https://dlpsgame.com/category/ps5/` + `God of war` → `https://dlpsgame.com/?s=God+of+war`
 *   (검색은 사이트 전체 대상이라 경로를 버리고 사이트 루트에서 검색합니다.)
 * - `https://search.example.com/find?q={query}` 처럼 `{query}` 자리가 있으면 그 자리에 넣습니다.
 * - 검색어가 비어 있으면 주소를 그대로 목록 페이지로 씁니다.
 */
object FichierSearchUrl {

    private val SCHEME = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://")
    private val ORIGIN = Regex("^(?:[a-zA-Z][a-zA-Z0-9+.-]*://)?([^/?#]+)")

    fun build(address: String, keyword: String): String {
        val raw = address.trim().ifBlank { FichierRequest.DEFAULT_ADDRESS }
        val withScheme = when {
            raw.startsWith("//") -> "https:$raw"
            SCHEME.containsMatchIn(raw) -> raw
            else -> "https://$raw"
        }
        val query = keyword.trim()
        if (query.isEmpty()) return withScheme

        val encoded = URLEncoder.encode(query, "UTF-8")
        if (withScheme.contains("{query}")) return withScheme.replace("{query}", encoded)

        val host = hostOf(withScheme) ?: return withScheme
        return "$host/?s=$encoded"
    }

    /** `https://dlpsgame.com` 형태의 사이트 루트(경로·쿼리 없이). */
    fun hostOf(url: String): String? {
        val match = ORIGIN.find(url.trim()) ?: return null
        val host = match.groupValues[1]
        if (host.isBlank()) return null
        return "https://$host"
    }

    /** 화면에 보여 줄 요청 설명. */
    fun describe(address: String, keyword: String): String {
        val host = hostOf(address.trim().ifBlank { FichierRequest.DEFAULT_ADDRESS })
            ?.removePrefix("https://")
            ?.removePrefix("http://")
            ?: "주소"
        val query = keyword.trim()
        return if (query.isEmpty()) host else "$host · $query"
    }
}
