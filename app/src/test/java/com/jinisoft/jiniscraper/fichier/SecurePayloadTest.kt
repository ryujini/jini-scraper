package com.jinisoft.jiniscraper.fichier

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/** 접힌 다운로드 영역(Base64) 풀기. */
class SecurePayloadTest {

    @Test
    fun `Base64 로 감싼 HTML 조각을 푼다`() {
        val html = "<p>Game : <a href=\"https://1fichier.com/?abc123\">1File</a></p>"
        val encoded = Base64.getEncoder().encodeToString(html.toByteArray(Charsets.UTF_8))
        assertEquals(html, SecurePayload.decode(encoded))
    }

    @Test
    fun `페이지 안의 data-payload 두 개를 찾는다`() {
        val one = Base64.getEncoder().encodeToString("<p>하나 <a href=\"https://1fichier.com/?one1\">1File</a></p>".toByteArray())
        val two = Base64.getEncoder().encodeToString("<p>둘 <a href=\"https://1fichier.com/?two2\">1File</a></p>".toByteArray())
        val html = """
            <div class="su-spoiler"><div class="secure-data" data-payload="$one"></div></div>
            <div class="su-spoiler"><div class="secure-data" data-payload='$two'></div></div>
        """.trimIndent()
        val fragments = SecurePayload.fragments(html)
        assertEquals(2, fragments.size)
        assertTrue(fragments[0].contains("?one1"))
        assertTrue(fragments[1].contains("?two2"))
    }

    @Test
    fun `패딩이 빠지고 줄바꿈이 섞여도 푼다`() {
        val html = "<p><a href=\"https://1fichier.com/?x9\">1File</a></p>"
        val encoded = Base64.getEncoder().encodeToString(html.toByteArray())
        val broken = encoded.trimEnd('=').chunked(16).joinToString("\n")
        assertEquals(html, SecurePayload.decode(broken))
    }

    @Test
    fun `HTML 이 아닌 값은 풀지 않는다`() {
        val encoded = Base64.getEncoder().encodeToString(ByteArray(64) { (it % 31).toByte() })
        assertNull(SecurePayload.decode(encoded))
        assertNull(SecurePayload.decode("짧음"))
        assertNull(SecurePayload.decode(""))
    }

    @Test
    fun `data-payload 가 없으면 빈 목록`() {
        assertTrue(SecurePayload.fragments("<html><body>평범한 페이지</body></html>").isEmpty())
    }
}
