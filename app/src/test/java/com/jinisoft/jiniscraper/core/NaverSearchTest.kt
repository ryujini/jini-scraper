package com.jinisoft.jiniscraper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NaverSearchTest {

    @Test
    fun `네이버 뉴스 검색 주소`() {
        val url = NaverSearch.buildUrl("에임드바이오", news = true)
        assertTrue(url.startsWith("https://search.naver.com/search.naver?where=news"))
        assertTrue(url.contains("query=%EC%97%90%EC%9E%84%EB%93%9C%EB%B0%94%EC%9D%B4%EC%98%A4"))
        assertTrue(url.contains("sort=1"))
        assertTrue(url.contains("start=1"))
    }

    @Test
    fun `네이버 일반 검색 주소`() {
        val url = NaverSearch.buildUrl("에임드바이오", news = false)
        assertTrue(url.contains("where=web"))
        assertTrue(url.contains("start=1"))
    }

    @Test
    fun `다음 페이지`() {
        assertTrue(NaverSearch.buildUrl("q", news = true, page = 3).contains("start=21"))
    }

    @Test
    fun `검색 라벨`() {
        assertEquals("네이버 뉴스 검색 · 에임드바이오", NaverSearch.label(" 에임드바이오 ", true))
        assertEquals("네이버 검색 · 에임드바이오", NaverSearch.label("에임드바이오", false))
    }

    @Test
    fun `쓰지 않는 빈 파라미터를 붙이지 않는다`() {
        val news = NaverSearch.buildUrl("윤드로저", news = true)
        assertEquals(
            "https://search.naver.com/search.naver?where=news&query=%EC%9C%A4%EB%93%9C%EB%A1%9C%EC%A0%80&sort=1&start=1",
            news,
        )
        assertTrue(!news.contains("pd="))
        assertTrue(!news.contains("ds="))
        assertTrue(!news.contains("de="))
        assertTrue(!news.contains("docid="))

        val web = NaverSearch.buildUrl(" 윤드로저 ", news = false)
        assertEquals(
            "https://search.naver.com/search.naver?where=web&query=%EC%9C%A4%EB%93%9C%EB%A1%9C%EC%A0%80&start=1",
            web,
        )
    }
}
