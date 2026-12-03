package com.jinisoft.jiniscraper.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.2.0 에서 더한 수집 엔진 동작(Content-Type·통계·카드 설명·페이지 기록). */
class ScrapeCoordinatorV12Test {

    private class FakeSource(
        private val static: Map<String, PageContent> = emptyMap(),
        private val contentType: String? = null,
    ) : PageSource {
        override val hasDynamic: Boolean get() = false
        val probed = mutableListOf<String>()

        override suspend fun staticFetch(url: String): PageContent =
            static[url] ?: throw IllegalStateException("정적 페이지 없음: $url")

        override suspend fun dynamicFetch(url: String): PageContent =
            throw IllegalStateException("동적 없음")

        override suspend fun probeContentType(url: String): String? {
            probed += url
            return contentType
        }
    }

    private fun coordinator(
        source: PageSource,
        follow: Boolean = true,
        onPage: ((PageRecord) -> Unit)? = null,
    ) = ScrapeCoordinator(
        source = source,
        options = ScrapeOptions(
            followSearchLinks = follow,
            maxSearchLinks = 20,
            minDelayMs = 0,
            maxDelayMs = 0,
        ),
        clock = { 1000L },
        sleeper = { },
        delayPicker = { 0L },
        onPage = onPage,
    )

    @Test
    fun `확장자 없는 주소도 Content-Type 이 파일이면 다운로드로 승격한다`() = runBlocking {
        val board = "https://example.com/board"
        val source = FakeSource(
            static = mapOf(
                board to PageContent(
                    finalUrl = board,
                    title = "자료실",
                    html = """<a href="/atchfile/1234">예산서</a><a href="/notice/1">공지</a>""",
                ),
            ),
            contentType = "application/pdf",
        )

        val outcome = coordinator(source, follow = false).run(
            request = ScrapeRequest(TargetKind.URL, board, "", mode = ProcessMode.STATIC, followSearchLinks = false),
            onProgress = { },
        )

        val result = (outcome as ScrapeOutcome.Success).result
        assertEquals(1, result.downloadCount)
        assertEquals("https://example.com/atchfile/1234", result.links[0].downloads[0].url)
        assertEquals(listOf("https://example.com/atchfile/1234"), source.probed)
    }

    @Test
    fun `HTML 로 내려오는 주소는 파일로 승격하지 않는다`() = runBlocking {
        val board = "https://example.com/board"
        val source = FakeSource(
            static = mapOf(
                board to PageContent(
                    finalUrl = board,
                    html = """<a href="/atchfile/1234">게시글</a>""",
                ),
            ),
            contentType = "text/html; charset=utf-8",
        )

        val outcome = coordinator(source, follow = false).run(
            request = ScrapeRequest(TargetKind.URL, board, "", mode = ProcessMode.STATIC, followSearchLinks = false),
            onProgress = { },
        )

        val result = (outcome as ScrapeOutcome.Success).result
        assertEquals(0, result.downloadCount)
    }

    @Test
    fun `검색 결과 카드의 설명과 출처를 다음 단계 대기 링크에 붙인다`() = runBlocking {
        val searchUrl = GoogleSearch.buildUrl("예산")
        val source = FakeSource(
            static = mapOf(
                searchUrl to PageContent(
                    finalUrl = searchUrl,
                    title = "예산 - Google 검색",
                    html = """<a href="https://example.com/news/1">2026 예산 확정</a>""",
                    serpSnippets = mapOf("https://example.com/news/1" to "정부가 내년 예산을 확정했습니다."),
                    serpSources = mapOf("https://example.com/news/1" to "example.com"),
                ),
            ),
        )
        val partials = mutableListOf<ScrapeResult>()

        coordinator(source, follow = true).run(
            request = ScrapeRequest(
                TargetKind.GOOGLE, "", "예산",
                mode = ProcessMode.STATIC, followSearchLinks = true, maxDepth = 2,
            ),
            onProgress = { },
            onPartial = { partials += it },
        )

        // 검색 결과 페이지를 읽은 직후에는 결과 링크가 '대기' 상태로 보이며 문구가 함께 보입니다.
        val link = partials.flatMap { it.links }.first { it.url == "https://example.com/news/1" }
        assertEquals("정부가 내년 예산을 확정했습니다.", link.snippet)
        assertEquals("example.com", link.source)
        assertEquals(searchUrl, link.parentUrl)
        assertEquals(2, link.depth)
    }

    @Test
    fun `단계별 통계를 결과에 남긴다`() = runBlocking {
        val board = "https://example.com/board"
        val source = FakeSource(
            static = mapOf(
                board to PageContent(
                    finalUrl = board,
                    title = "게시판",
                    description = "설명",
                    content = "본문",
                    html = """<a href="/notice/1">공지</a><a href="/files/a.pdf">자료</a>""",
                ),
            ),
        )

        val outcome = coordinator(source, follow = false).run(
            request = ScrapeRequest(TargetKind.URL, board, "", mode = ProcessMode.STATIC, followSearchLinks = false),
            onProgress = { },
        )

        val stats = (outcome as ScrapeOutcome.Success).result.stats
        assertEquals(1, stats.pagesVisited)
        assertEquals(1, stats.contentsCollected)
        // 파일 1개 + 1단계에서 '기타'로 남은 링크 1개
        assertEquals(2, stats.linksFound)
        assertEquals(0, stats.failedPages)
        assertTrue(stats.summary().contains("방문 1곳"))
    }

    @Test
    fun `살펴본 페이지를 페이지 기록으로 넘긴다`() = runBlocking {
        val board = "https://example.com/board"
        val records = mutableListOf<PageRecord>()
        val source = FakeSource(
            static = mapOf(
                board to PageContent(
                    finalUrl = board,
                    title = "게시판",
                    description = "설명",
                    content = "본문",
                    images = listOf("https://example.com/img/a.jpg"),
                    html = """<a href="/files/a.pdf">자료</a>""",
                ),
            ),
        )

        coordinator(source, follow = false, onPage = { records += it }).run(
            request = ScrapeRequest(TargetKind.URL, board, "", mode = ProcessMode.STATIC, followSearchLinks = false),
            onProgress = { },
        )

        val root = records.firstOrNull { it.url == "https://example.com/board" }
        assertNotNull(root)
        assertEquals("게시판", root!!.title)
        assertEquals("설명", root.description)
        assertEquals(1, root.depth)
        assertEquals(PageRecord.STATUS_OK, root.status)
        assertTrue(root.files.contains("https://example.com/files/a.pdf"))
        assertTrue(root.images.contains("https://example.com/img/a.jpg"))
    }

    @Test
    fun `열지 못한 페이지는 실패로 기록하고 통계에 센다`() = runBlocking {
        val board = "https://example.com/board"
        val records = mutableListOf<PageRecord>()
        val source = FakeSource(
            static = mapOf(
                board to PageContent(
                    finalUrl = board,
                    title = "게시판",
                    html = """<a href="/notice/1">공지</a>""",
                ),
            ),
        )

        val outcome = coordinator(source, follow = true, onPage = { records += it }).run(
            request = ScrapeRequest(TargetKind.URL, board, "", mode = ProcessMode.STATIC, maxDepth = 2),
            onProgress = { },
        )

        val result = (outcome as ScrapeOutcome.Success).result
        assertEquals(1, result.stats.failedPages)
        assertEquals(2, result.stats.pagesVisited)
        assertTrue(records.any { it.status == PageRecord.STATUS_FAILED })
    }
}
