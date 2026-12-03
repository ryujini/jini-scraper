package com.jinisoft.jiniscraper.fichier

import com.jinisoft.jiniscraper.core.PageContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/**
 * 코드·지역 제목(`CUSA57767 – USA`) 묶음, 버전 설명(`Game + Update 1.01 (7.00+) :`),
 * 지원 언어(`Voice`·`Screen Languages`·표의 `LANGUAGE`)를 함께 뽑는지.
 */
class DetailExtractorGroupTest {

    private val detailUrl = "https://dlpsgame.com/god-of-war-ragnarok-ps5/"

    private fun payloadBlock(html: String, title: String = "Link Download"): String {
        val encoded = Base64.getEncoder().encodeToString(html.toByteArray(Charsets.UTF_8))
        return """
            <div class="su-spoiler su-spoiler-closed">
              <div class="su-spoiler-title">$title</div>
              <div class="su-spoiler-content">
                <div class="secure-data" data-payload="$encoded"></div>
              </div>
            </div>
        """.trimIndent()
    }

    private fun page(html: String) = PageContent(finalUrl = detailUrl, html = html)

    @Test
    fun `코드 지역 제목과 버전 설명과 지원 언어를 함께 뽑는다`() {
        val block = """
            <p>PPSA08330 – EUR</p>
            <p>Game (v06.006) (Backport 4.xx+) (Valhalla DLC) : <a href="https://downloadgameps3.net/archives/44304">Akia</a> – <a href="https://1fichier.com/?tzmt9ek8v6dc04nlk2cv">1File</a></p>
            <p>Password: DLPSGAME.COM</p>
            <p>Voice : English, French, German and Italian</p>
            <p>Screen Languages : French, German, English, Korean, Japanese</p>
        """.trimIndent()

        val result = DetailExtractor.extract(page(payloadBlock(block)))

        assertEquals(1, result.links.size)
        val link = result.links.first()
        assertEquals("https://1fichier.com/?tzmt9ek8v6dc04nlk2cv", link.url)
        assertEquals("PPSA08330 – EUR", link.group)
        assertEquals("Game (v06.006) (Backport 4.xx+) (Valhalla DLC)", link.label)
        assertTrue(link.languages.contains("Voice: English"))
        assertTrue(link.languages.contains("Screen Languages: French"))
        assertEquals(listOf("https://downloadgameps3.net/archives/44304"), result.intermediates)
        assertEquals("PPSA08330 – EUR", result.seeds.single().heading)
        assertEquals("Game (v06.006) (Backport 4.xx+) (Valhalla DLC)", result.seeds.single().label)
    }

    @Test
    fun `글 안의 여러 묶음을 각각의 제목으로 나눈다`() {
        val first = """
            <p>CUSA57767 – USA</p>
            <p>Game + Update 1.01 (7.00+) : <a href="https://1fichier.com/?aaaaaaaaaaaa1111">1File</a></p>
            <p>Voice : English, Korean</p>
        """.trimIndent()
        val second = """
            <p>PPSA16817 – USA</p>
            <p>DLC : <a href="https://1fichier.com/?bbbbbbbbbbbb2222">1File</a></p>
            <p>Screen Languages : English</p>
        """.trimIndent()
        val html = """
            <html><body><div class="post-body">
              ${payloadBlock(first)}
              ${payloadBlock(second)}
            </div></body></html>
        """.trimIndent()

        val result = DetailExtractor.extract(page(html))
        assertEquals(2, result.links.size)
        val byGroup = result.links.associateBy { it.group }
        assertEquals("Game + Update 1.01 (7.00+)", byGroup.getValue("CUSA57767 – USA").label)
        assertEquals("DLC", byGroup.getValue("PPSA16817 – USA").label)
        assertTrue(byGroup.getValue("CUSA57767 – USA").languages.contains("Voice: English, Korean"))
        assertTrue(byGroup.getValue("PPSA16817 – USA").languages.contains("Screen Languages: English"))
    }

    @Test
    fun `접힌 영역 바로 위 문단의 코드 지역 제목도 그 묶음으로 쓴다`() {
        val block = """
            <p>Game + Update 1.05 (8.00+) : <a href="https://1fichier.com/?cccccccccccc3333">1File</a></p>
        """.trimIndent()
        val html = """
            <html><body><div class="post-body">
              <p>PPSA16817 &#8211; USA</p>
              ${payloadBlock(block)}
            </div></body></html>
        """.trimIndent()

        val result = DetailExtractor.extract(page(html))
        assertEquals(1, result.links.size)
        assertEquals("PPSA16817 – USA", result.links.single().group)
        assertEquals("Game + Update 1.05 (8.00+)", result.links.single().label)
    }

    @Test
    fun `본문 표의 LANGUAGE 값도 지원 언어로 뽑는다`() {
        val html = """
            <html><body>
              <table>
                <tr><th>GAME</th><th>LANGUAGE</th></tr>
                <tr><td>God of War</td><td>English, Korean, Japanese</td></tr>
              </table>
              <p><a href="https://1fichier.com/?dddddddddddd4444">1File</a></p>
            </body></html>
        """.trimIndent()

        val result = DetailExtractor.extract(page(html))
        assertEquals("Language: English, Korean, Japanese", result.languages)
        assertEquals("Language: English, Korean, Japanese", result.links.single().languages)
    }

    @Test
    fun `제목이 없어도 미러 이름 대신 문단 앞부분을 링크 이름으로 쓴다`() {
        val html = """
            <html><body>
              <p>Game + Update 2.00 (9.00+) : <a href="https://1fichier.com/?eeeeeeeeeeee5555">1File</a></p>
            </body></html>
        """.trimIndent()

        val result = DetailExtractor.extract(page(html))
        assertEquals("Game + Update 2.00 (9.00+)", result.links.single().label)
        assertEquals("", result.links.single().group)
    }

    @Test
    fun `제목 문단이 아니면 코드 제목으로 읽지 않는다`() {
        assertNull(DetailExtractor.headingOf("Game + Update 1.01 (7.00+) :"))
        assertNull(DetailExtractor.headingOf("Screen Languages : English"))
        assertEquals("CUSA57767 – USA", DetailExtractor.headingOf("CUSA57767 – USA"))
        assertEquals("PPSA08330 – EUR", DetailExtractor.headingOf("PPSA08330 &#8211; EUR".replace("&#8211;", "–")))
        assertEquals("PPSA08331 – EUR", DetailExtractor.headingOf("PPSA08331 (EUR)"))
        assertFalse(DetailExtractor.headingOf("PPSA08331 (EUR)").isNullOrBlank())
    }
}
