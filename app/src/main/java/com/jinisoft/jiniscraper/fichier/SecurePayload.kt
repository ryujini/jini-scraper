package com.jinisoft.jiniscraper.fichier

import java.util.Base64

/**
 * 상세 페이지의 접힌 다운로드 영역(`div.secure-data[data-payload="..."]`)을 풉니다.
 *
 * 이 사이트는 'Link Download' 접힌 영역 안에 Base64 로 인코딩한 HTML 조각을 넣어 두고,
 * 펼칠 때 자바스크립트로 디코딩해 그립니다. 그래서 정적으로 받은 HTML 에는 1fichier 주소가
 * 보이지 않습니다. 여기서 Base64 를 풀어 그 안의 링크까지 읽습니다.
 */
object SecurePayload {

    private val PAYLOAD_ATTR = Regex(
        """data-payload\s*=\s*(?:"([^"]*)"|'([^']*)')""",
        RegexOption.IGNORE_CASE,
    )
    private val URL_SAFE = Regex("[^A-Za-z0-9+/=]")

    /** 페이지 안의 모든 data-payload 를 Base64 로 풀어 HTML 조각 목록으로 돌려줍니다. */
    fun fragments(html: String): List<String> {
        if (html.isBlank() || !html.contains("data-payload", ignoreCase = true)) return emptyList()
        val out = LinkedHashSet<String>()
        PAYLOAD_ATTR.findAll(html).forEach { match ->
            val raw = match.groupValues[1].ifBlank { match.groupValues[2] }
            decode(raw)?.let { out.add(it) }
        }
        return out.toList()
    }

    /**
     * Base64 문자열 하나를 HTML 조각으로 풉니다. 풀 수 없거나 HTML 로 보이지 않으면 null.
     *
     * - 표준/URL-safe 알파벳, 빠진 패딩(`=`), 줄바꿈을 모두 받아 줍니다.
     * - 이미 HTML 이면 그대로 돌려줍니다.
     */
    fun decode(value: String): String? {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("<")) return trimmed.takeIf { it.contains(">") }

        val compact = trimmed.replace(Regex("\\s+"), "")
            .replace('-', '+')
            .replace('_', '/')
        val cleaned = URL_SAFE.replace(compact, "")
        if (cleaned.length < 16) return null
        val padded = cleaned + "=".repeat((4 - cleaned.length % 4) % 4)

        val text = runCatching {
            String(Base64.getDecoder().decode(padded), Charsets.UTF_8)
        }.getOrNull() ?: return null

        if (!looksLikeHtml(text)) return null
        return text
    }

    /** 디코딩 결과가 사람이 읽을 HTML 조각인지(깨진 바이너리가 아닌지). */
    private fun looksLikeHtml(text: String): Boolean {
        if (text.contains('<') && text.contains('>')) {
            val bad = text.count { it.code < 0x09 || (it.code in 0x0E..0x1F) }
            return bad * 20 < text.length
        }
        // 링크가 든 평문 조각이면 그대로 씁니다.
        return text.contains("http")
    }
}
