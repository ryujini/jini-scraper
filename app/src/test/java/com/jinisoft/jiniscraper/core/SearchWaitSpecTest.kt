package com.jinisoft.jiniscraper.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchWaitSpecTest {

    @Test
    fun `구글 검색 주소를 알아본다`() {
        assertTrue(SearchWaitSpec.isSearchResultsPage("https://www.google.com/search?q=%EC%82%BC%EC%84%B1%EC%A0%84%EC%9E%90"))
        assertTrue(SearchWaitSpec.isSearchResultsPage("https://www.google.co.kr/search?q=a"))
        assertTrue(SearchWaitSpec.isSearchResultsPage("https://search.naver.com/search.naver?where=news&query=a"))
        assertFalse(SearchWaitSpec.isSearchResultsPage("https://example.com/search?q=a"))
        assertFalse(SearchWaitSpec.isSearchResultsPage(""))
    }

    @Test
    fun `결과가 다 그려졌는지 판단한다`() {
        assertTrue(SearchWaitSpec.isReady(12, true, noResults = false, blocked = false))
        assertFalse(SearchWaitSpec.isReady(2, true, noResults = false, blocked = false))
        assertFalse(SearchWaitSpec.isReady(12, false, noResults = false, blocked = false))
        assertTrue(SearchWaitSpec.isReady(0, false, noResults = true, blocked = false))
        assertTrue(SearchWaitSpec.isReady(0, false, noResults = false, blocked = true))
    }

    @Test
    fun `차단 화면과 결과 없음 문구를 알아본다`() {
        assertTrue(SearchWaitSpec.isChallenge("https://www.google.com/sorry/index?continue=x", ""))
        assertTrue(SearchWaitSpec.isChallenge("https://consent.google.com/ml?continue=x", ""))
        assertTrue(SearchWaitSpec.isChallenge("https://www.google.com/search?q=a", "Our systems have detected unusual traffic"))
        assertFalse(SearchWaitSpec.isChallenge("https://www.google.com/search?q=a", "삼성전자 뉴스"))

        assertTrue(SearchWaitSpec.saysNoResults("<div>일치하는 검색결과가 없습니다</div>"))
        assertTrue(SearchWaitSpec.saysNoResults("Your search - did not match any documents."))
        assertFalse(SearchWaitSpec.saysNoResults("삼성전자 뉴스 목록"))
    }

    @Test
    fun `검색 결과 링크가 없는 정적 페이지는 WebView 로 다시 그린다`() {
        val searchUrl = "https://www.google.com/search?q=삼성전자"
        val empty = PageContent(
            finalUrl = searchUrl,
            html = "<html><body><a href=\"https://www.google.com/preferences\">설정</a></body></html>",
        )
        assertTrue(SearchWaitSpec.needsRendering(empty, searchUrl))

        val withResults = PageContent(
            finalUrl = searchUrl,
            html = """
                <html><body>
                  <a href="https://news.example.com/1">기사1</a>
                  <a href="https://news.example.com/2">기사2</a>
                  <a href="https://news.example.com/3">기사3</a>
                </body></html>
            """.trimIndent(),
        )
        assertFalse(SearchWaitSpec.needsRendering(withResults, searchUrl))
    }

    @Test
    fun `검색 주소가 아니면 다시 그리지 않는다`() {
        val page = PageContent(finalUrl = "https://example.com/board", html = "<a href=\"/x\">x</a>")
        assertFalse(SearchWaitSpec.needsRendering(page, "https://example.com/board"))
    }
}
