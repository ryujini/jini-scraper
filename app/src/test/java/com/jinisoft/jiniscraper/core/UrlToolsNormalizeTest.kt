package com.jinisoft.jiniscraper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class UrlToolsNormalizeTest {

    @Test
    fun `기본 포트를 지우고 빈 경로는 슬래시 하나`() {
        assertEquals("https://example.com/", UrlTools.normalize("https://Example.com:443"))
        assertEquals("http://example.com/", UrlTools.normalize("http://example.com:80"))
        assertEquals("https://example.com/", UrlTools.normalize("https://example.com/"))
    }

    @Test
    fun `기본 포트가 아니면 남긴다`() {
        assertEquals("https://example.com:8443/board", UrlTools.normalize("https://example.com:8443/board/"))
    }

    @Test
    fun `끝 슬래시를 하나로 통일한다`() {
        assertEquals(
            UrlTools.normalize("https://example.com/board/1"),
            UrlTools.normalize("https://example.com/board/1/"),
        )
        assertEquals("https://example.com/board", UrlTools.normalize("https://example.com/board/"))
    }

    @Test
    fun `조각을 지운다`() {
        assertEquals("https://example.com/board?id=3", UrlTools.normalize("https://example.com/board?id=3#reply"))
    }

    @Test
    fun `추적 파라미터만 지우고 콘텐츠 파라미터는 남긴다`() {
        assertEquals(
            "https://example.com/view?no=12&page=3",
            UrlTools.normalize("https://example.com/view?utm_source=x&no=12&gclid=abc&page=3&fbclid=y"),
        )
    }

    @Test
    fun `http 와 https 는 다른 주소로 둔다`() {
        assertNotEquals(
            UrlTools.normalize("http://example.com/a"),
            UrlTools.normalize("https://example.com/a"),
        )
    }

    @Test
    fun `호스트 끝점과 대소문자를 정리한다`() {
        assertEquals("https://example.com/a", UrlTools.normalize("https://EXAMPLE.com./a"))
    }

    @Test
    fun `비교용 정리 결과는 같은 주소를 같은 값으로 만든다`() {
        val a = UrlTools.normalize("https://example.com/board/1?utm_campaign=spring#top")
        val b = UrlTools.normalize("https://EXAMPLE.com:443/board/1/")
        assertEquals(a, b)
    }
}
