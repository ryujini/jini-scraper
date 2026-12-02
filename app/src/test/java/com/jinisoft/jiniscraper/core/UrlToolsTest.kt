package com.jinisoft.jiniscraper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlToolsTest {

    @Test
    fun `구글 검색 래핑 링크를 실제 주소로 푼다`() {
        val wrapped = "https://www.google.com/url?q=https%3A%2F%2Fexample.com%2Fa%3Fb%3D1&sa=U&ved=abc"
        assertEquals("https://example.com/a?b=1", UrlTools.unwrap(wrapped))
    }

    @Test
    fun `구글 나라별 도메인도 같은 방식으로 푼다`() {
        val wrapped = "https://www.google.co.kr/url?q=https://example.org/report&sa=t"
        assertEquals("https://example.org/report", UrlTools.unwrap(wrapped))
    }

    @Test
    fun `덕덕고와 페이스북 리다이렉트를 푼다`() {
        assertEquals(
            "https://example.org/x",
            UrlTools.unwrap("https://duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.org%2Fx&rut=1"),
        )
        assertEquals(
            "https://example.net/p",
            UrlTools.unwrap("https://l.facebook.com/l.php?u=https%3A%2F%2Fexample.net%2Fp&h=AT"),
        )
    }

    @Test
    fun `빙의 base64 목적지를 푼다`() {
        val url = "https://www.bing.com/ck/a?!&&p=a&u=a1aHR0cHM6Ly9leGFtcGxlLm5ldC9wYWdl&ntb=1"
        assertEquals("https://example.net/page", UrlTools.unwrap(url))
    }

    @Test
    fun `이미 일반 주소면 그대로 둔다`() {
        assertEquals("https://example.com/a?b=1", UrlTools.unwrap("https://example.com/a?b=1"))
    }

    @Test
    fun `상대 경로를 절대 주소로 바꾼다`() {
        assertEquals(
            "https://example.com/c",
            UrlTools.resolve("https://example.com/a/b", "../c"),
        )
        assertEquals(
            "https://other.com/x",
            UrlTools.resolve("https://example.com/a", "//other.com/x"),
        )
    }

    @Test
    fun `자바스크립트와 메일 링크는 주소가 아니다`() {
        assertNull(UrlTools.resolve("https://example.com", "javascript:void(0)"))
        assertNull(UrlTools.resolve("https://example.com", "mailto:a@b.com"))
        assertNull(UrlTools.resolve("https://example.com", "#top"))
    }

    @Test
    fun `비교용 주소는 추적 파라미터와 조각을 지운다`() {
        assertEquals(
            "https://example.com/a?id=3",
            UrlTools.normalize("https://Example.com/a?utm_source=news&id=3#section"),
        )
    }

    @Test
    fun `http 주소만 허용한다`() {
        assertTrue(UrlTools.isHttp("https://example.com"))
        assertTrue(UrlTools.isHttp("http://example.com"))
        assertFalse(UrlTools.isHttp("ftp://example.com"))
        assertFalse(UrlTools.isHttp("example.com"))
    }

    @Test
    fun `구글 도메인 판별`() {
        assertTrue(UrlTools.isGoogleHost("www.google.com"))
        assertTrue(UrlTools.isGoogleHost("google.co.kr"))
        assertFalse(UrlTools.isGoogleHost("notgoogle.com"))
    }
}
