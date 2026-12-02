package com.jinisoft.jiniscraper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ResultFilterTest {

    private fun sample() = ScrapeResult(
        targetLabel = "example.com",
        targetUrl = "https://example.com",
        keyword = "",
        mode = ProcessMode.AUTO,
        links = listOf(
            SearchLink(
                title = "자료실 A",
                url = "https://example.com/a",
                links = listOf(
                    DownloadLink("https://example.com/a.pdf", "a.pdf", "https://example.com/a"),
                    DownloadLink("https://example.com/a.mp4", "a.mp4", "https://example.com/a", LinkKind.VIDEO),
                ),
            ),
            SearchLink(
                title = "영상만",
                url = "https://example.com/b",
                links = listOf(
                    DownloadLink("https://example.com/b.m3u8", "b.m3u8", "https://example.com/b", LinkKind.VIDEO),
                ),
            ),
            SearchLink(
                title = "뉴스",
                url = "https://example.com/c",
                links = listOf(
                    DownloadLink(
                        "https://n.news.naver.com/mnews/article/001/0012345678",
                        "기사",
                        "https://example.com/c",
                        LinkKind.NEWS,
                    ),
                ),
            ),
            SearchLink(
                title = "사진",
                url = "https://example.com/d",
                links = listOf(
                    DownloadLink("https://example.com/a/photo.jpg", "사진", "https://example.com/d", LinkKind.IMAGE),
                ),
            ),
            SearchLink(title = "링크 없음", url = "https://example.com/e"),
        ),
    )

    @Test
    fun `전체는 모든 검색 링크를 그대로`() {
        val filtered = ResultFilter.apply(sample(), ResultKind.ALL)
        assertEquals(5, filtered.size)
    }

    @Test
    fun `다운로드만 고르면 파일 링크만 남는다`() {
        val filtered = ResultFilter.apply(sample(), ResultKind.DOWNLOAD)
        assertEquals(1, filtered.size)
        assertEquals("자료실 A", filtered[0].title)
        assertTrue(filtered[0].links.all { it.kind == LinkKind.DOWNLOAD })
    }

    @Test
    fun `동영상만 고르면 영상 링크만 남는다`() {
        val filtered = ResultFilter.apply(sample(), ResultKind.VIDEO)
        assertEquals(2, filtered.size)
        assertTrue(filtered.all { link -> link.links.all { it.kind == LinkKind.VIDEO } })
    }

    @Test
    fun `종류별 개수`() {
        val result = sample()
        assertEquals(5, ResultFilter.count(result, ResultKind.ALL))
        assertEquals(1, ResultFilter.count(result, ResultKind.DOWNLOAD))
        assertEquals(2, ResultFilter.count(result, ResultKind.VIDEO))
        assertEquals(1, ResultFilter.count(result, ResultKind.NEWS))
        assertEquals(1, ResultFilter.count(result, ResultKind.IMAGE))
        assertTrue(ResultFilter.isEmpty(sample().copy(links = emptyList()), ResultKind.VIDEO))
    }

    @Test
    fun `사진만 고르면 사진 링크만 남는다`() {
        val filtered = ResultFilter.apply(sample(), ResultKind.IMAGE)
        assertEquals(1, filtered.size)
        assertEquals("사진", filtered[0].title)
        assertTrue(filtered[0].links.all { it.kind == LinkKind.IMAGE })
    }

    @Test
    fun `뉴스만 고르면 기사 링크만 남는다`() {
        val filtered = ResultFilter.apply(sample(), ResultKind.NEWS)
        assertEquals(1, filtered.size)
        assertEquals("뉴스", filtered[0].title)
        assertTrue(filtered[0].links.all { it.kind == LinkKind.NEWS })
    }
}
