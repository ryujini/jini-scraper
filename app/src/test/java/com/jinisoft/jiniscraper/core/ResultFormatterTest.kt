package com.jinisoft.jiniscraper.core

import org.junit.Assert.assertTrue
import org.junit.Test

class ResultFormatterTest {

    @Test
    fun `검색 링크별로 다운로드 주소를 묶어 쓴다`() {
        val result = ScrapeResult(
            targetLabel = "Google 검색 · 예산",
            targetUrl = "https://www.google.com/search?q=예산",
            keyword = "예산",
            mode = ProcessMode.AUTO,
            links = listOf(
                SearchLink(
                    title = "2026 예산 자료실",
                    url = "https://example.com/board/1",
                    links = listOf(
                        DownloadLink("https://example.com/files/budget.pdf", "예산서 PDF", "https://example.com/board/1"),
                    ),
                ),
                SearchLink("자료 없음", "https://example.com/board/2", note = "이 페이지에서는 다운로드 링크를 찾지 못했습니다"),
            ),
            adSkipped = 2,
        )

        val text = ResultFormatter.toPlainText(result)
        assertTrue(text.contains("지니스크랩 결과"))
        assertTrue(text.contains("검색 링크 2개"))
        assertTrue(text.contains("다운로드 링크 1개"))
        assertTrue(text.contains("광고 2건 제외"))
        assertTrue(text.contains("https://example.com/files/budget.pdf"))
        assertTrue(text.contains("이 페이지에서는 다운로드 링크를 찾지 못했습니다"))
    }

    @Test
    fun `키워드가 없어도 결과를 쓴다`() {
        val result = ScrapeResult(
            targetLabel = "example.com",
            targetUrl = "https://example.com",
            keyword = "",
            mode = ProcessMode.STATIC,
            links = emptyList(),
        )
        assertTrue(ResultFormatter.toPlainText(result).contains("(키워드 없음)"))
    }
}
