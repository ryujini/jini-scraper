package com.jinisoft.jiniscraper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HtmlLinkParserTest {

    private val html = """
        <html><head><title>자료실</title></head>
        <body>
          <a href="/notice/1">공지사항</a>
          <a href="/notice/1">공지사항(중복)</a>
          <a href="https://example.com/files/report.pdf">2026 보고서 PDF</a>
          <a href="javascript:void(0)">스크립트</a>
          <a href="mailto:help@example.com">메일</a>
          <a href="#top">위로</a>
          <div data-href="/download/77">자료 받기</div>
          <button data-url="/files/plan.hwp">계획서</button>
          <a href="https://doubleclick.net/ad/1">광고</a>
          <a href="/download/9" download>내려받기</a>
        </body></html>
    """.trimIndent()

    @Test
    fun `상대 주소를 절대 주소로 모은다`() {
        val links = HtmlLinkParser.parse(html, "https://example.com/board")
        assertTrue(links.any { it.url == "https://example.com/notice/1" })
        assertTrue(links.any { it.url == "https://example.com/files/report.pdf" })
    }

    @Test
    fun `data 속성에 숨은 링크도 줍는다`() {
        val links = HtmlLinkParser.parse(html, "https://example.com/board")
        assertTrue(links.any { it.url == "https://example.com/download/77" })
        assertTrue(links.any { it.url == "https://example.com/files/plan.hwp" })
    }

    @Test
    fun `자바스크립트 메일 조각 링크는 버린다`() {
        val links = HtmlLinkParser.parse(html, "https://example.com/board")
        assertFalse(links.any { it.url.startsWith("javascript") })
        assertFalse(links.any { it.url.startsWith("mailto") })
        assertFalse(links.any { it.url.endsWith("#top") })
    }

    @Test
    fun `같은 주소는 한 번만, 제목은 살린다`() {
        val links = HtmlLinkParser.parse(html, "https://example.com/board")
        val notice = links.filter { it.url == "https://example.com/notice/1" }
        assertEquals(1, notice.size)
        assertEquals("공지사항", notice.first().text)
    }

    @Test
    fun `download 속성을 표시한다`() {
        val links = HtmlLinkParser.parse(html, "https://example.com/board")
        val file = links.first { it.url == "https://example.com/download/9" }
        assertTrue(file.downloadAttr)
    }

    @Test
    fun `제목과 본문 앞부분을 읽는다`() {
        assertEquals("자료실", HtmlLinkParser.title(html))
        assertTrue(HtmlLinkParser.textSample(html).contains("공지사항"))
    }

    @Test
    fun `빈 문서는 빈 결과`() {
        assertTrue(HtmlLinkParser.parse("", "https://example.com").isEmpty())
    }

    @Test
    fun `사진 요소와 srcset 을 줍는다`() {
        val page = """
            <html><body>
              <img src="/img/photo.jpg" alt="현장 사진">
              <img src="/img/tiny.gif" width="1" height="1" alt="픽셀">
              <img src="/img/lazy.png" data-src="/img/lazy-real.png" alt="게으른">
              <picture>
                <source srcset="/img/small.webp 480w, /img/big.webp 1200w">
                <img src="/img/fallback.jpg" alt="그림">
              </picture>
            </body></html>
        """.trimIndent()
        val links = HtmlLinkParser.parse(page, "https://example.com/news/1")

        assertTrue(links.any { it.url == "https://example.com/img/photo.jpg" && it.image })
        assertTrue(links.any { it.url == "https://example.com/img/big.webp" })
        assertTrue(links.any { it.url == "https://example.com/img/fallback.jpg" })
        assertFalse(links.any { it.url.endsWith("tiny.gif") })
    }

    @Test
    fun `영상 요소는 media 로 표시한다`() {
        val page = """
            <html><body>
              <video src="/media/clip.mp4"></video>
              <iframe src="https://player.example.com/embed/1"></iframe>
            </body></html>
        """.trimIndent()
        val links = HtmlLinkParser.parse(page, "https://example.com")
        assertTrue(links.first { it.url.endsWith("clip.mp4") }.media)
        assertTrue(links.first { it.url.contains("player.example.com") }.media)
    }
}
