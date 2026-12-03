package com.jinisoft.jiniscraper.core

import org.junit.Assert.assertEquals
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
        assertTrue(
            SearchWaitSpec.isChallenge(
                "https://m.search.naver.com/search.naver?where=m_news&query=%EC%9C%A4%EB%93%9C%EB%A1%9C%EC%A0%80",
                "검색 서비스 이용이 제한되었습니다\n잠시 후 다시 시도해 주세요.",
            ),
        )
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

    @Test
    fun `상단 메뉴와 로그인 링크는 결과 수에 세지 않는다`() {
        val searchUrl = "https://www.google.com/search?q=예산"
        val links = listOf(
            RawLink("https://accounts.google.com/ServiceLogin", "로그인"),
            RawLink("https://www.google.com/preferences", "설정"),
            RawLink("https://policies.google.com/privacy", "개인정보"),
            RawLink("https://support.google.com/websearch", "도움말"),
            RawLink("https://www.google.com/search?q=예산&tbm=news", "뉴스"),
            RawLink("https://example.com/a", "결과1"),
            RawLink("https://www.youtube.com/watch?v=abc123", "결과2"),
            RawLink("https://www.google.com/finance/quote/005930:KRX", "결과3"),
            RawLink("https://www.instagram.com/example", "결과4"),
        )
        // 외부 사이트·유튜브·구글 금융 결과는 남고, 계정·정책·설정·검색 탭만 빠집니다.
        assertEquals(4, SearchWaitSpec.countResultLinks(links, searchUrl))
    }

    @Test
    fun `결과 링크 수로 준비 여부를 판단한다`() {
        assertTrue(SearchWaitSpec.isResultsReady(6, true, noResults = false, blocked = false))
        assertFalse(SearchWaitSpec.isResultsReady(5, true, noResults = false, blocked = false))
        assertFalse(SearchWaitSpec.isResultsReady(20, false, noResults = false, blocked = false))
        assertTrue(SearchWaitSpec.isResultsReady(0, false, noResults = true, blocked = false))
        assertTrue(SearchWaitSpec.isResultsReady(0, false, noResults = false, blocked = true))
    }

    @Test
    fun `네이버 검색은 검색 화면 링크를 빼고 기사 링크는 결과로 센다`() {
        val searchUrl = NaverSearch.buildUrl("에임드바이오")
        val links = listOf(
            RawLink("https://search.naver.com/search.naver?where=news", "뉴스"),
            RawLink("https://nid.naver.com/nidlogin", "로그인"),
            RawLink("https://help.naver.com/alias/news/news_43.naver", "도움말"),
            RawLink("https://n.news.naver.com/mnews/article/001/0012345678", "네이버 뉴스 기사"),
            RawLink("https://news.naver.com/main/read.naver?oid=001", "네이버 뉴스"),
            RawLink("https://www.hankyung.com/article/2026120212345", "한경 기사"),
        )
        // 네이버 '검색 화면' 링크는 빠지고, n.news.naver.com·news.naver.com·언론사 기사는 모두 결과입니다.
        assertEquals(3, SearchWaitSpec.countResultLinks(links, searchUrl))
    }

    @Test
    fun `결과 링크가 모자라면 다시 그릴 대상으로 본다`() {
        val searchUrl = "https://www.google.com/search?q=삼성전자"
        val oneResult = PageContent(
            finalUrl = searchUrl,
            html = "<html><body><a href=\"https://news.example.com/1\">기사1</a></body></html>",
        )
        assertTrue(SearchWaitSpec.needsRendering(oneResult, searchUrl))
    }
}
