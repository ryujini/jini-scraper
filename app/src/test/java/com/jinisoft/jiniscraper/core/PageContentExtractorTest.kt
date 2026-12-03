package com.jinisoft.jiniscraper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageContentExtractorTest {

    private val articleText = "본문 첫 문장입니다. " +
        "이 글은 페이지 본문 추출이 머리말과 꼬리말, 메뉴, 광고를 빼고 제대로 되는지 확인하기 위한 긴 문장입니다. ".repeat(3) +
        "본문 마지막 문장입니다."

    private val html = """
        <html><head>
          <title>2026 예산 자료실</title>
          <meta name="description" content="2026년 예산 자료를 모아 둔 페이지입니다.">
          <meta name="author" content="홍길동">
          <meta property="article:published_time" content="2026-12-01T09:30:00+09:00">
          <meta property="og:image" content="/img/og-cover.jpg">
          <link rel="canonical" href="/board/1">
        </head>
        <body>
          <header><a href="/">홈</a><p>머리말 안내</p></header>
          <nav><a href="/menu/1">메뉴 항목</a></nav>
          <div class="adsbygoogle" data-ad-slot="123"><a href="/ad/1">광고 링크</a></div>
          <article>
            <h1>2026 예산 자료실</h1>
            <h2>자료 목록</h2>
            <p>$articleText</p>
            <img src="/img/photo.jpg" alt="현장 사진">
            <img src="/img/logo.png" alt="로고">
            <img src="/img/tiny.gif" width="1" height="1" alt="픽셀">
            <div style="background-image:url('/img/bg.jpg')">배경</div>
            <video src="/media/clip.mp4" poster="/img/poster.jpg"></video>
            <iframe src="https://player.example.com/embed/abc"></iframe>
            <a href="/files/doc.pdf">예산서 PDF</a>
            <a href="/notice/2">공지사항</a>
          </article>
          <footer><p>꼬리말 안내</p></footer>
          <script>var scriptText = '스크립트 내용';</script>
        </body></html>
    """.trimIndent()

    @Test
    fun `제목과 메타 정보를 뽑는다`() {
        val meta = PageContentExtractor.extract(html, "https://example.com/board/1")
        assertEquals("2026 예산 자료실", meta.title)
        assertEquals("2026년 예산 자료를 모아 둔 페이지입니다.", meta.description)
        assertEquals("홍길동", meta.author)
        assertEquals("2026-12-01T09:30:00+09:00", meta.publishedAt)
        assertEquals("https://example.com/board/1", meta.canonicalUrl)
        assertTrue(meta.headings.contains("2026 예산 자료실"))
        assertTrue(meta.headings.contains("자료 목록"))
    }

    @Test
    fun `본문에서 머리말 꼬리말 메뉴 광고 스크립트를 뺀다`() {
        val meta = PageContentExtractor.extract(html, "https://example.com/board/1")
        assertTrue(meta.content.contains("본문 첫 문장"))
        assertTrue(meta.content.contains("본문 마지막 문장"))
        assertFalse(meta.content.contains("머리말 안내"))
        assertFalse(meta.content.contains("꼬리말 안내"))
        assertFalse(meta.content.contains("메뉴 항목"))
        assertFalse(meta.content.contains("광고 링크"))
        assertFalse(meta.content.contains("스크립트 내용"))
    }

    @Test
    fun `사진은 og 이미지와 srcset 배경 이미지를 모두 모으고 잡음은 뺀다`() {
        val meta = PageContentExtractor.extract(html, "https://example.com/board/1")
        assertTrue(meta.images.contains("https://example.com/img/og-cover.jpg"))
        assertTrue(meta.images.contains("https://example.com/img/photo.jpg"))
        assertTrue(meta.images.contains("https://example.com/img/bg.jpg"))
        assertTrue(meta.images.contains("https://example.com/img/poster.jpg"))
        assertFalse(meta.images.any { it.endsWith("logo.png") })
        assertFalse(meta.images.any { it.endsWith("tiny.gif") })
    }

    @Test
    fun `동영상과 파일 주소를 모은다`() {
        val meta = PageContentExtractor.extract(html, "https://example.com/board/1")
        assertTrue(meta.videos.contains("https://example.com/media/clip.mp4"))
        assertTrue(meta.videos.contains("https://player.example.com/embed/abc"))
        assertTrue(meta.files.contains("https://example.com/files/doc.pdf"))
    }

    @Test
    fun `페이지 내용에 추출 결과를 채운다`() {
        val page = PageContent(
            finalUrl = "https://example.com/board/1",
            title = "2026 예산 자료실",
            html = html,
            textSample = "",
        )
        val enriched = PageContentExtractor.enrich(page)
        assertEquals("2026년 예산 자료를 모아 둔 페이지입니다.", enriched.description)
        assertTrue(enriched.content.isNotBlank())
        assertTrue(enriched.images.isNotEmpty())
        assertTrue(enriched.files.isNotEmpty())
    }

    @Test
    fun `빈 HTML 은 빈 결과`() {
        val meta = PageContentExtractor.extract("", "https://example.com")
        assertTrue(meta.content.isBlank())
        assertTrue(meta.images.isEmpty())
    }
}
