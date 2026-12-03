package com.jinisoft.jiniscraper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ResultCodecTest {

    private fun sample(): ScrapeResult = ScrapeResult(
        targetLabel = "Google 검색 · 삼성전자",
        targetUrl = "https://www.google.com/search?q=삼성전자",
        keyword = "삼성전자",
        mode = ProcessMode.AUTO,
        links = listOf(
            SearchLink(
                title = "삼성전자 뉴스",
                url = "https://example.com/news/1",
                links = listOf(
                    DownloadLink(
                        url = "https://example.com/file.pdf",
                        label = "보고서.pdf",
                        fromUrl = "https://example.com/news/1",
                        kind = LinkKind.DOWNLOAD,
                    ),
                    DownloadLink(
                        url = "https://example.com/v.mp4",
                        label = "영상",
                        fromUrl = "https://example.com/news/1",
                        kind = LinkKind.VIDEO,
                    ),
                ),
                note = "2개 찾음",
            ),
            SearchLink(title = "두 번째", url = "https://example.com/news/2"),
        ),
        adSkipped = 3,
        duplicatesSkipped = 4,
        targetReached = true,
        startedAt = 1000L,
        finishedAt = 2000L,
        stats = ScrapeStats(
            searchResults = 12,
            pagesVisited = 5,
            contentsCollected = 4,
            linksFound = 9,
            duplicatesRemoved = 4,
            failedPages = 1,
            adsRemoved = 3,
        ),
    )

    @Test
    fun `저장했다 읽으면 결과가 그대로 살아난다`() {
        val restored = ResultCodec.decode(ResultCodec.encode(sample()))
        assertNotNull(restored)
        val result = restored!!
        assertEquals("Google 검색 · 삼성전자", result.targetLabel)
        assertEquals("삼성전자", result.keyword)
        assertEquals(ProcessMode.AUTO, result.mode)
        assertEquals(2, result.links.size)
        assertEquals(1, result.downloadCount)
        assertEquals(1, result.videoCount)
        assertEquals(3, result.adSkipped)
        assertEquals(4, result.duplicatesSkipped)
        assertTrue(result.targetReached)
        assertEquals("보고서.pdf", result.links[0].links[0].label)
        assertEquals("2개 찾음", result.links[0].note)
        assertNull(result.links[1].note)
        assertEquals(12, result.stats.searchResults)
        assertEquals(5, result.stats.pagesVisited)
        assertEquals(4, result.stats.contentsCollected)
        assertEquals(1, result.stats.failedPages)
    }

    @Test
    fun `빈 문자열이나 깨진 JSON 은 null`() {
        assertNull(ResultCodec.decode(""))
        assertNull(ResultCodec.decode("not json"))
        assertNull(ResultCodec.decode("{\"v\":9}"))
    }

    @Test
    fun `링크가 하나도 없으면 복원하지 않는다`() {
        val empty = ScrapeResult(
            targetLabel = "빈 결과",
            targetUrl = "",
            keyword = "",
            mode = ProcessMode.STATIC,
            links = emptyList(),
        )
        assertNull(ResultCodec.decode(ResultCodec.encode(empty)))
    }
}
