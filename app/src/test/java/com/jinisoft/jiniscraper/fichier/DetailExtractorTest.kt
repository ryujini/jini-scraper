package com.jinisoft.jiniscraper.fichier

import com.jinisoft.jiniscraper.core.PageContent
import com.jinisoft.jiniscraper.core.RawLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/** 상세 페이지(본문 + 접힌 Base64 영역)에서 1fichier 주소·경유 페이지 뽑기. */
class DetailExtractorTest {

    private val detailUrl = "https://dlpsgame.com/neptunia-game-maker-revolution-ps5/"

    private val payloadHtml = """
        <p>PPSA16817 &#8211; USA</p>
        <p>Game (v01.000.000) : <a href="https://downloadgameps3.net/archives/55454" target="_blank" rel="noopener">Akia &#8211; Rootz &#8211; Viki &#8211; Data</a></p>
        <p>DLC : <a href="https://downloadgameps3.net/archives/55452" target="_blank" rel="noopener">Download</a></p>
        <p><a href="https://1fichier.com/?7ube447bnspmn1j7lbk6&amp;af=2899507" target="_blank">1File</a></p>
        <p>( <a href="https://downloadgameps3.com/guide-download-game/" target="_blank" rel="noopener noreferrer">Guide Download</a> &#8211;
            <a href="https://downloadgameps3.com/guide-download-game-use-jdownload/" target="_blank">Tool Download</a>)</p>
    """.trimIndent()

    private fun page(html: String): PageContent = PageContent(finalUrl = detailUrl, html = html)

    private fun payloadBlock(html: String): String {
        val encoded = Base64.getEncoder().encodeToString(html.toByteArray(Charsets.UTF_8))
        return """<div class="su-spoiler su-spoiler-closed">
            <div class="su-spoiler-title">Link Download</div>
            <div class="su-spoiler-content">
              <div class="secure-data" data-payload="$encoded"></div>
            </div>
          </div>"""
    }

    @Test
    fun `접힌 영역 안의 1fichier 주소와 경유 페이지를 찾는다`() {
        val html = """
            <html><body><div class="post-body">
              <p>Neptunia Game Maker REvolution</p>
              ${payloadBlock(payloadHtml)}
            </div></body></html>
        """.trimIndent()

        val result = DetailExtractor.extract(page(html))

        assertEquals(1, result.payloadCount)
        assertEquals(1, result.links.size)
        assertEquals("https://1fichier.com/?7ube447bnspmn1j7lbk6", result.links[0].url)
        assertEquals("1File", result.links[0].label)
        assertEquals(
            listOf(
                "https://downloadgameps3.net/archives/55454",
                "https://downloadgameps3.net/archives/55452",
            ),
            result.intermediates,
        )
        assertFalse(result.intermediates.any { it.contains("guide-download") })
    }

    @Test
    fun `본문에 그대로 적힌 1fichier 주소도 찾는다`() {
        val html = """
            <html><body>
              <p><a href="https://1fichier.com/?f5p7ifnfqe7dvvprknx6">Part 1</a></p>
              <p><a href="https://1fichier.com/?f5p7ifnfqe7dvvprknx6">Part 1 (중복)</a></p>
              <p><a href="https://filecrypt.cc/Container/1B5BA4BD77.html">Filecrypt</a></p>
              <p><a href="https://x.com/qtr_703/status/1">SNS</a></p>
            </body></html>
        """.trimIndent()

        val result = DetailExtractor.extract(page(html))
        assertEquals(1, result.links.size)
        assertEquals("Part 1", result.links[0].label)
        assertEquals(listOf("https://filecrypt.cc/Container/1B5BA4BD77.html"), result.intermediates)
    }

    @Test
    fun `동적 엔진의 링크 목록에서도 찾는다`() {
        val result = DetailExtractor.extract(
            PageContent(
                finalUrl = detailUrl,
                links = listOf(
                    RawLink("https://1fichier.com/?0ey4jepuoz", "1File"),
                    RawLink("https://downloadgameps3.net/archives/18667", "Download"),
                    RawLink("https://www.youtube.com/watch?v=1", "영상"),
                ),
            ),
        )
        assertEquals(1, result.links.size)
        assertEquals("https://1fichier.com/?0ey4jepuoz", result.links[0].url)
        assertEquals(listOf("https://downloadgameps3.net/archives/18667"), result.intermediates)
    }

    @Test
    fun `1fichier 주소가 없으면 빈 결과`() {
        val result = DetailExtractor.extract(page("<html><body><p>설명만 있는 글</p></body></html>"))
        assertTrue(result.links.isEmpty())
        assertTrue(result.intermediates.isEmpty())
    }
}
