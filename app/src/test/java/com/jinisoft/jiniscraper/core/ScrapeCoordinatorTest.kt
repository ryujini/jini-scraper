package com.jinisoft.jiniscraper.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrapeCoordinatorTest {

    private class FakeSource(
        static: Map<String, PageContent> = emptyMap(),
        dynamic: Map<String, PageContent> = emptyMap(),
    ) : PageSource {
        override val hasDynamic: Boolean get() = dynamic.isNotEmpty()
        val static = HashMap(static)
        private val dynamic = HashMap(dynamic)
        val staticCalls = mutableListOf<String>()
        val dynamicCalls = mutableListOf<String>()

        override suspend fun staticFetch(url: String): PageContent {
            staticCalls += url
            return static[url] ?: throw IllegalStateException("정적 페이지 없음: $url")
        }

        override suspend fun dynamicFetch(url: String): PageContent {
            dynamicCalls += url
            return dynamic[url] ?: throw IllegalStateException("동적 페이지 없음: $url")
        }
    }

    private fun coordinator(
        source: PageSource,
        follow: Boolean = true,
        maxLinks: Int = 10,
        delays: MutableList<Long>? = null,
        delay: Long = 0L,
    ) = ScrapeCoordinator(
        source = source,
        options = ScrapeOptions(
            followSearchLinks = follow,
            maxSearchLinks = maxLinks,
            minDelayMs = 0,
            maxDelayMs = 0,
        ),
        clock = { 1000L },
        sleeper = { delays?.add(it) },
        delayPicker = { delay },
    )

    @Test
    fun `구글 검색에서 검색 링크와 다운로드 링크를 함께 모은다`() = runBlocking {
        val searchUrl = GoogleSearch.buildUrl("예산")
        val source = FakeSource(
            static = mapOf(
                searchUrl to PageContent(
                    finalUrl = searchUrl,
                    title = "예산 - Google 검색",
                    html = """
                        <a href="/url?q=https://example.com/board/1&sa=U">2026 예산 자료실</a>
                        <a href="https://example.com/board/1">중복</a>
                        <a href="https://doubleclick.net/ad/1">광고</a>
                        <a href="https://www.google.com/search?q=예산&start=10">다음</a>
                        <a href="https://example.com/board/2">예산 공고</a>
                    """.trimIndent(),
                ),
                "https://example.com/board/1" to PageContent(
                    finalUrl = "https://example.com/board/1",
                    title = "자료실",
                    html = """<a href="/files/2026-budget.pdf">예산서 PDF</a><a href="/notice/9">공지</a>""",
                ),
            ),
        )

        val outcome = coordinator(source).run(
            request = ScrapeRequest(
                targetKind = TargetKind.GOOGLE,
                url = "",
                keyword = "예산",
                mode = ProcessMode.STATIC,
            ),
            onProgress = { },
        )

        assertTrue(outcome is ScrapeOutcome.Success)
        val result = (outcome as ScrapeOutcome.Success).result
        assertEquals(2, result.links.size)
        assertEquals(1, result.adSkipped)
        assertEquals("2026 예산 자료실", result.links[0].title)
        assertEquals(1, result.links[0].downloads.size)
        assertEquals("https://example.com/files/2026-budget.pdf", result.links[0].downloads[0].url)
        assertEquals(1, result.downloadCount)
        assertEquals(0, result.videoCount)
    }

    @Test
    fun `동영상 링크는 다운로드와 따로 분류한다`() = runBlocking {
        val board = "https://example.com/board"
        val source = FakeSource(
            static = mapOf(
                board to PageContent(
                    finalUrl = board,
                    html = "<a href='/n/1'>영상 자료</a>",
                ),
                "https://example.com/n/1" to PageContent(
                    finalUrl = "https://example.com/n/1",
                    html = """
                        <a href="/files/report.pdf">보고서</a>
                        <video src="/media/clip.mp4"></video>
                        <iframe src="https://player.example.com/embed/abc"></iframe>
                        <a href="/media/stream.m3u8">스트리밍</a>
                    """.trimIndent(),
                ),
            ),
        )

        val outcome = coordinator(source).run(
            request = ScrapeRequest(TargetKind.URL, board, "", mode = ProcessMode.STATIC),
            onProgress = { },
        )

        val result = (outcome as ScrapeOutcome.Success).result
        assertEquals(1, result.downloadCount)
        // <video> 와 .m3u8 만 동영상이고, 정체를 알 수 없는 iframe(embed/abc)은 동영상이 아닙니다.
        assertEquals(2, result.videoCount)
        assertTrue(result.links[0].videos.none { it.url.contains("embed/abc") })
        assertTrue(result.links[0].downloads.all { it.kind == LinkKind.DOWNLOAD })
        assertTrue(result.links[0].videos.all { it.kind == LinkKind.VIDEO })
    }

    @Test
    fun `직접 URL 에서는 키워드가 들어간 링크만 남긴다`() = runBlocking {
        val source = FakeSource(
            static = mapOf(
                "https://example.com/board" to PageContent(
                    finalUrl = "https://example.com/board",
                    title = "게시판",
                    html = """
                        <a href="/board/1">예산 자료</a>
                        <a href="/board/2">날씨 이야기</a>
                        <a href="/board/3">2026 예산 계획</a>
                    """.trimIndent(),
                ),
            ),
        )

        val outcome = coordinator(source, follow = false).run(
            request = ScrapeRequest(
                targetKind = TargetKind.URL,
                url = "https://example.com/board",
                keyword = "예산",
                mode = ProcessMode.STATIC,
                followSearchLinks = false,
            ),
            onProgress = { },
        )

        val result = (outcome as ScrapeOutcome.Success).result
        // 1단계: 페이지에서 찾은 링크가 '기타' 결과로 그대로 남습니다.
        assertEquals(1, result.links.size)
        assertEquals(2, result.otherCount)
        assertTrue(result.links[0].others.none { it.url.endsWith("/board/2") })
    }

    @Test
    fun `내부 들어가기를 끄면 현재 페이지 링크를 기타로 모은다`() = runBlocking {
        val source = FakeSource(
            static = mapOf(
                "https://example.com/board" to PageContent(
                    finalUrl = "https://example.com/board",
                    title = "게시판",
                    html = """<a href="/board/1">예산 자료</a><a href="/board/2">예산 공고</a>""",
                ),
            ),
        )

        val outcome = coordinator(source, follow = false).run(
            request = ScrapeRequest(
                targetKind = TargetKind.URL,
                url = "https://example.com/board",
                keyword = "",
                mode = ProcessMode.STATIC,
                followSearchLinks = false,
            ),
            onProgress = { },
        )

        val result = (outcome as ScrapeOutcome.Success).result
        assertEquals(1, result.links.size)
        assertEquals(2, result.otherCount)
        assertEquals(0, result.downloadCount)
        assertEquals(1, source.staticCalls.size)
    }

    @Test
    fun `캡차 화면이면 그 자리에서 멈춘다`() = runBlocking {
        val searchUrl = GoogleSearch.buildUrl("x")
        val source = FakeSource(
            static = mapOf(
                searchUrl to PageContent(
                    finalUrl = searchUrl,
                    title = "Before you continue",
                    textSample = "우리는 로봇이 아닙니다",
                    html = "<html><body>로봇이 아닙니다</body></html>",
                ),
            ),
        )

        val outcome = coordinator(source).run(
            request = ScrapeRequest(
                targetKind = TargetKind.GOOGLE,
                url = "",
                keyword = "x",
                mode = ProcessMode.STATIC,
            ),
            onProgress = { },
        )

        assertTrue(outcome is ScrapeOutcome.NeedsManualCheck)
        val manual = outcome as ScrapeOutcome.NeedsManualCheck
        assertEquals("봇 확인(캡차) 화면이 떴습니다", manual.reason)
        assertEquals(searchUrl, manual.url)
        assertNotNull(manual.resume)
    }

    @Test
    fun `차단된 페이지에서 멈추고 확인 뒤 그 지점부터 이어서 한다`() = runBlocking {
        val board = "https://example.com/board"
        val source = FakeSource(
            static = mapOf(
                board to PageContent(
                    finalUrl = board,
                    title = "게시판",
                    html = """<a href="/n/1">1</a><a href="/n/2">2</a><a href="/n/3">3</a>""",
                ),
                "https://example.com/n/1" to PageContent(
                    finalUrl = "https://example.com/n/1",
                    html = """<a href="/files/a.pdf">a</a>""",
                ),
                "https://example.com/n/2" to PageContent(
                    finalUrl = "https://example.com/n/2",
                    statusCode = 403,
                    html = "<html><body>Forbidden</body></html>",
                ),
                "https://example.com/n/3" to PageContent(
                    finalUrl = "https://example.com/n/3",
                    html = """<a href="/files/c.pdf">c</a>""",
                ),
            ),
        )
        val request = ScrapeRequest(TargetKind.URL, board, "", mode = ProcessMode.STATIC)

        val first = coordinator(source).run(request = request, onProgress = { })
        assertTrue(first is ScrapeOutcome.NeedsManualCheck)
        val manual = first as ScrapeOutcome.NeedsManualCheck
        assertEquals("https://example.com/n/2", manual.url)
        assertEquals("https://example.com/n/2", manual.resume.queue.first().url)
        assertEquals(1, manual.resume.done.size)
        assertEquals(1, manual.resume.totalFiles)

        // 사용자가 확인을 마쳤으니 그 페이지가 열리도록 바뀐 상황
        source.static["https://example.com/n/2"] = PageContent(
            finalUrl = "https://example.com/n/2",
            html = """<a href="/files/b.pdf">b</a>""",
        )

        val second = coordinator(source).run(
            request = request.copy(manualVerified = true),
            resume = manual.resume,
            onProgress = { },
        )
        assertTrue(second is ScrapeOutcome.Success)
        val result = (second as ScrapeOutcome.Success).result
        assertEquals(3, result.links.size)
        assertEquals(3, result.downloadCount)
        // 이미 처리한 페이지는 다시 받지 않습니다.
        assertEquals(1, source.staticCalls.count { it == "https://example.com/n/1" })
        assertEquals(1, source.staticCalls.count { it == board })
    }

    @Test
    fun `중간 결과를 바로바로 내보낸다`() = runBlocking {
        val board = "https://example.com/board"
        val source = FakeSource(
            static = mapOf(
                board to PageContent(
                    finalUrl = board,
                    html = """<a href="/n/1">1</a><a href="/n/2">2</a>""",
                ),
                "https://example.com/n/1" to PageContent("https://example.com/n/1", html = "<a href='/a.pdf'>a</a>"),
                "https://example.com/n/2" to PageContent("https://example.com/n/2", html = "<a href='/b.pdf'>b</a>"),
            ),
        )
        val partials = mutableListOf<ScrapeResult>()

        coordinator(source).run(
            request = ScrapeRequest(TargetKind.URL, board, "", mode = ProcessMode.STATIC),
            onProgress = { },
            onPartial = { partials += it },
        )

        assertTrue(partials.size >= 3)
        assertEquals(2, partials.first().links.size)
        assertEquals(0, partials.first().fileCount)
        assertEquals(2, partials.last().fileCount)
    }

    @Test
    fun `페이지 사이에 넣는 대기 시간을 쓴다`() = runBlocking {
        val board = "https://example.com/board"
        val source = FakeSource(
            static = mapOf(
                board to PageContent(
                    finalUrl = board,
                    html = """<a href="/n/1">1</a><a href="/n/2">2</a><a href="/n/3">3</a>""",
                ),
                "https://example.com/n/1" to PageContent("https://example.com/n/1", html = "<a href='/a.pdf'>a</a>"),
                "https://example.com/n/2" to PageContent("https://example.com/n/2", html = "<a href='/b.pdf'>b</a>"),
                "https://example.com/n/3" to PageContent("https://example.com/n/3", html = "<a href='/c.pdf'>c</a>"),
            ),
        )
        val delays = mutableListOf<Long>()

        coordinator(source, delays = delays, delay = 1234L).run(
            request = ScrapeRequest(TargetKind.URL, board, "", mode = ProcessMode.STATIC),
            onProgress = { },
        )

        assertEquals(listOf(1234L, 1234L), delays)
    }

    @Test
    fun `자동 모드에서는 빈 정적 페이지를 동적으로 다시 읽는다`() = runBlocking {
        val url = "https://example.com/app"
        val source = FakeSource(
            static = mapOf(
                url to PageContent(
                    finalUrl = url,
                    title = "앱",
                    html = "<html><body><div id='root'></div><noscript>enable javascript</noscript></body></html>",
                ),
            ),
            dynamic = mapOf(
                url to PageContent(
                    finalUrl = url,
                    title = "앱",
                    links = listOf(
                        RawLink("https://example.com/app/item/1", "첫 글"),
                        RawLink("https://example.com/app/item/2", "둘째 글"),
                    ),
                ),
            ),
        )

        val outcome = coordinator(source, follow = false).run(
            request = ScrapeRequest(
                targetKind = TargetKind.URL,
                url = url,
                keyword = "",
                mode = ProcessMode.AUTO,
                followSearchLinks = false,
            ),
            onProgress = { },
        )

        val result = (outcome as ScrapeOutcome.Success).result
        // 1단계: 동적으로 읽어 온 링크가 '기타' 결과로 바로 잡힙니다.
        assertEquals(1, result.links.size)
        assertEquals(2, result.otherCount)
        assertTrue(source.dynamicCalls.contains(url))
    }

    @Test
    fun `찾은 링크가 없으면 실패로 알린다`() = runBlocking {
        val source = FakeSource(
            static = mapOf(
                "https://example.com/empty" to PageContent(
                    finalUrl = "https://example.com/empty",
                    title = "빈 페이지",
                    html = "<html><body><p>내용 없음</p></body></html>",
                ),
            ),
        )

        val outcome = coordinator(source).run(
            request = ScrapeRequest(
                targetKind = TargetKind.URL,
                url = "https://example.com/empty",
                keyword = "",
                mode = ProcessMode.STATIC,
            ),
            onProgress = { },
        )

        assertTrue(outcome is ScrapeOutcome.Failed)
    }

    @Test
    fun `키워드가 없으면 구글 검색을 시작하지 않는다`() = runBlocking {
        val outcome = coordinator(FakeSource()).run(
            request = ScrapeRequest(TargetKind.GOOGLE, "", "  ", mode = ProcessMode.STATIC),
            onProgress = { },
        )
        assertTrue(outcome is ScrapeOutcome.Failed)
    }

    @Test
    fun `주소가 http 가 아니면 실패`() = runBlocking {
        val outcome = coordinator(FakeSource()).run(
            request = ScrapeRequest(TargetKind.URL, "example.com", "", mode = ProcessMode.STATIC),
            onProgress = { },
        )
        assertTrue(outcome is ScrapeOutcome.Failed)
    }

    @Test
    fun `동적 모드인데 웹뷰가 없으면 안내한다`() = runBlocking {
        val source = FakeSource(
            static = mapOf(
                "https://example.com" to PageContent("https://example.com", html = "<a href='/a'>a</a>"),
            ),
        )
        val outcome = coordinator(source).run(
            request = ScrapeRequest(TargetKind.URL, "https://example.com", "", mode = ProcessMode.DYNAMIC),
            onProgress = { },
        )
        assertTrue(outcome is ScrapeOutcome.Failed)
        assertTrue((outcome as ScrapeOutcome.Failed).message.contains("동적"))
    }

    @Test
    fun `다운로드 개수 제한을 지킨다`() = runBlocking {
        val html = (1..5).joinToString("") { "<a href='/files/f$it.pdf'>f$it</a>" }
        val source = FakeSource(
            static = mapOf(
                "https://example.com/board" to PageContent(
                    finalUrl = "https://example.com/board",
                    html = "<a href='/board/1'>자료</a>",
                ),
                "https://example.com/board/1" to PageContent(
                    finalUrl = "https://example.com/board/1",
                    html = html,
                ),
            ),
        )
        val coordinator = ScrapeCoordinator(
            source = source,
            options = ScrapeOptions(
                followSearchLinks = true,
                maxSearchLinks = 10,
                maxDownloadsPerLink = 2,
                minDelayMs = 0,
                maxDelayMs = 0,
            ),
            sleeper = { },
        )
        val outcome = coordinator.run(
            request = ScrapeRequest(TargetKind.URL, "https://example.com/board", "", mode = ProcessMode.STATIC),
            onProgress = { },
        )
        val result = (outcome as ScrapeOutcome.Success).result
        assertEquals(2, result.downloadCount)
    }

    @Test
    fun `목표 건수에 도달하면 남은 페이지를 살펴보지 않는다`() = runBlocking {
        val board = "https://example.com/board"
        val html = """<a href="/n/1">1</a><a href="/n/2">2</a><a href="/n/3">3</a><a href="/n/4">4</a>"""
        val pages = HashMap<String, PageContent>()
        pages[board] = PageContent(finalUrl = board, html = html)
        (1..4).forEach { i ->
            pages["https://example.com/n/$i"] = PageContent(
                finalUrl = "https://example.com/n/$i",
                html = "<a href='/files/f$i.pdf'>f$i</a>",
            )
        }
        val source = FakeSource(static = pages)

        val outcome = coordinator(source, maxLinks = 10).run(
            request = ScrapeRequest(
                targetKind = TargetKind.URL,
                url = board,
                keyword = "",
                mode = ProcessMode.STATIC,
                targetCount = 2,
            ),
            onProgress = { },
        )

        val result = (outcome as ScrapeOutcome.Success).result
        assertEquals(2, result.downloadCount)
        assertTrue(result.targetReached)
        // 남은 검색 링크는 목록에 그대로 남겨 둔다(화면이 갑자기 줄지 않게).
        assertEquals(4, result.links.size)
        assertEquals(0, source.staticCalls.count { it == "https://example.com/n/3" })
        assertEquals(0, source.staticCalls.count { it == "https://example.com/n/4" })
    }

    @Test
    fun `목표가 0이면 끝까지 살펴본다`() = runBlocking {
        val board = "https://example.com/board"
        val source = FakeSource(
            static = mapOf(
                board to PageContent(finalUrl = board, html = "<a href='/n/1'>1</a><a href='/n/2'>2</a>"),
                "https://example.com/n/1" to PageContent("https://example.com/n/1", html = "<a href='/a.pdf'>a</a>"),
                "https://example.com/n/2" to PageContent("https://example.com/n/2", html = "<a href='/b.pdf'>b</a>"),
            ),
        )
        val outcome = coordinator(source).run(
            request = ScrapeRequest(TargetKind.URL, board, "", mode = ProcessMode.STATIC, targetCount = 0),
            onProgress = { },
        )
        val result = (outcome as ScrapeOutcome.Success).result
        assertEquals(2, result.downloadCount)
        assertTrue(!result.targetReached)
    }

    @Test
    fun `동영상만 고르면 동영상만 모으고 그 건수로 목표를 센다`() = runBlocking {
        val board = "https://example.com/board"
        val source = FakeSource(
            static = mapOf(
                board to PageContent(finalUrl = board, html = "<a href='/n/1'>1</a><a href='/n/2'>2</a>"),
                "https://example.com/n/1" to PageContent(
                    "https://example.com/n/1",
                    html = "<a href='/a.pdf'>a</a><video src='/v/1.mp4'></video>",
                ),
                "https://example.com/n/2" to PageContent(
                    "https://example.com/n/2",
                    html = "<a href='/b.pdf'>b</a><video src='/v/2.mp4'></video>",
                ),
            ),
        )

        val outcome = coordinator(source).run(
            request = ScrapeRequest(
                targetKind = TargetKind.URL,
                url = board,
                keyword = "",
                mode = ProcessMode.STATIC,
                targetCount = 1,
                collectKind = ResultKind.VIDEO,
            ),
            onProgress = { },
        )

        val result = (outcome as ScrapeOutcome.Success).result
        assertEquals(0, result.downloadCount)
        assertEquals(1, result.videoCount)
        assertTrue(result.targetReached)
        assertEquals(0, source.staticCalls.count { it == "https://example.com/n/2" })
    }

    @Test
    fun `다운로드만 고르면 동영상은 모으지 않는다`() = runBlocking {
        val board = "https://example.com/board"
        val source = FakeSource(
            static = mapOf(
                board to PageContent(finalUrl = board, html = "<a href='/n/1'>1</a>"),
                "https://example.com/n/1" to PageContent(
                    "https://example.com/n/1",
                    html = "<a href='/a.pdf'>a</a><video src='/v/1.mp4'></video>",
                ),
            ),
        )
        val outcome = coordinator(source).run(
            request = ScrapeRequest(
                targetKind = TargetKind.URL,
                url = board,
                keyword = "",
                mode = ProcessMode.STATIC,
                collectKind = ResultKind.DOWNLOAD,
            ),
            onProgress = { },
        )
        val result = (outcome as ScrapeOutcome.Success).result
        assertEquals(1, result.downloadCount)
        assertEquals(0, result.videoCount)
    }

    @Test
    fun `깊이 1이면 현재 페이지 링크를 기타로 모으고 들어가지 않는다`() = runBlocking {
        val board = "https://example.com/board"
        val source = FakeSource(
            static = mapOf(
                board to PageContent(finalUrl = board, html = "<a href='/n/1'>1</a><a href='/n/2'>2</a>"),
                "https://example.com/n/1" to PageContent("https://example.com/n/1", html = "<a href='/a.pdf'>a</a>"),
                "https://example.com/n/2" to PageContent("https://example.com/n/2", html = "<a href='/b.pdf'>b</a>"),
            ),
        )
        val outcome = coordinator(source, follow = false).run(
            request = ScrapeRequest(
                TargetKind.URL, board, "", mode = ProcessMode.STATIC, followSearchLinks = false, maxDepth = 1,
            ),
            onProgress = { },
        )
        val result = (outcome as ScrapeOutcome.Success).result
        // 루트 한狮에 링크 2개가 '기타'로 잡히고, 안쪽 페이지는 열지 않습니다.
        assertEquals(1, result.links.size)
        assertEquals(2, result.otherCount)
        assertEquals(0, result.downloadCount)
        assertEquals(1, source.staticCalls.size)
        assertEquals(null, result.links[0].note)
    }

    @Test
    fun `구글 검색 1단계에서도 결과 링크가 바로 잡힌다`() = runBlocking {
        val searchUrl = GoogleSearch.buildUrl("예산")
        val source = FakeSource(
            static = mapOf(
                searchUrl to PageContent(
                    finalUrl = searchUrl,
                    title = "예산 - Google 검색",
                    html = """
                        <a href="https://www.example.com/a">2026 예산 제1호</a>
                        <a href="https://www.example.org/b">예산 편성 지침</a>
                        <a href="https://www.hankyung.com/article/2026120212345">예산 뉴스</a>
                    """.trimIndent(),
                ),
            ),
        )

        val outcome = coordinator(source, follow = false).run(
            request = ScrapeRequest(
                TargetKind.GOOGLE, "", "예산",
                mode = ProcessMode.STATIC, followSearchLinks = false, maxDepth = 1, targetCount = 20,
            ),
            onProgress = { },
        )

        val result = (outcome as ScrapeOutcome.Success).result
        assertEquals(1, result.links.size)
        // 네이버·구글 결과 페이지 링크가 '기타'로, 뉴스는 뉴스로 잡힙니다(예전엔 0건).
        assertEquals(2, result.otherCount)
        assertEquals(1, result.newsCount)
        assertEquals(3, result.fileCount)
        assertEquals(0, result.stats.failedPages)
    }

    @Test
    fun `네이버 검색 1단계에서 뉴스 기사와 결과 링크가 모두 잡힌다`() = runBlocking {
        val searchUrl = NaverSearch.buildUrl("윤드로저")
        val source = FakeSource(
            static = mapOf(
                searchUrl to PageContent(
                    finalUrl = searchUrl,
                    title = "윤드로저 : 네이버 뉴스검색",
                    html = """
                        <a href="https://www.naver.com/">네이버</a>
                        <a href="https://search.naver.com/?ssc=tab.news.all&where=news">뉴스 탭</a>
                        <a href="https://dict.naver.com/dict.search?query=윤드로저">사전</a>
                        <a href="https://n.news.naver.com/mnews/article/277/0005721167?sid=102">네이버 뉴스 기사</a>
                        <a href="https://www.mediafine.co.kr/news/articleView.html?idxno=77417">언론사 기사</a>
                        <a href="https://news.example.com/notice">관련 보도</a>
                        <a href="https://search.naver.com/search.naver?where=news">뉴스 탭2</a>
                    """.trimIndent(),
                ),
            ),
        )

        val outcome = coordinator(source, follow = false).run(
            request = ScrapeRequest(
                TargetKind.NAVER, "", "윤드로저",
                mode = ProcessMode.STATIC, followSearchLinks = false, maxDepth = 1, targetCount = 20,
            ),
            onProgress = { },
        )

        val result = (outcome as ScrapeOutcome.Success).result
        assertEquals(1, result.newsCount)
        // 나머지 결과 페이지는 '기타'로 잡히고, 네이버 자체 서비스(홈·검색 탭·사전)는 빠집니다.
        assertEquals(2, result.otherCount)
        val others = result.links[0].others.map { it.url }
        assertTrue(others.none { it.contains("search.naver.com") })
        assertTrue(others.none { it.contains("www.naver.com") })
        assertTrue(others.none { it.contains("dict.naver.com") })
    }

    @Test
    fun `네이버 자동 검색 차단 화면이면 사람 확인으로 넘긴다`() = runBlocking {
        val searchUrl = NaverSearch.buildUrl("윤드로저")
        val denied = PageContent(
            finalUrl = "https://m.search.naver.com/search.naver?where=m_news&query=%EC%9C%A4%EB%93%9C%EB%A1%9C%EC%A0%80",
            title = "윤드로저 :: 네이버 뉴스검색",
            html = "<div id='m_search_deny_notice'>검색 서비스 이용이 제한되었습니다</div>",
            textSample = "검색 서비스 이용이 제한되었습니다",
            statusCode = 403,
        )
        val source = FakeSource(static = mapOf(searchUrl to denied))

        val outcome = coordinator(source, follow = false).run(
            request = ScrapeRequest(
                TargetKind.NAVER, "", "윤드로저",
                mode = ProcessMode.AUTO, followSearchLinks = false, maxDepth = 1,
            ),
            onProgress = { },
        )

        val check = (outcome as ScrapeOutcome.NeedsManualCheck)
        assertEquals(PageHeuristics.NAVER_DENY_REASON, check.reason)
    }

    @Test
    fun `자동 모드에서는 네이버 차단 페이지를 동적으로 다시 읽는다`() = runBlocking {
        val searchUrl = NaverSearch.buildUrl("윤드로저")
        val denied = PageContent(
            finalUrl = searchUrl,
            title = "네이버",
            html = "<div id='m_search_deny_notice'>검색 서비스 이용이 제한되었습니다</div>",
            statusCode = 403,
        )
        val rendered = PageContent(
            finalUrl = searchUrl,
            title = "윤드로저 : 네이버 뉴스검색",
            links = listOf(
                RawLink("https://n.news.naver.com/mnews/article/277/0005721167", "네이버 뉴스 기사"),
                RawLink("https://www.mediafine.co.kr/news/articleView.html?idxno=77417", "언론사 기사"),
            ),
        )
        val source = FakeSource(static = mapOf(searchUrl to denied), dynamic = mapOf(searchUrl to rendered))

        val outcome = coordinator(source, follow = false).run(
            request = ScrapeRequest(
                TargetKind.NAVER, "", "윤드로저",
                mode = ProcessMode.AUTO, followSearchLinks = false, maxDepth = 1,
            ),
            onProgress = { },
        )

        val result = (outcome as ScrapeOutcome.Success).result
        assertTrue(source.dynamicCalls.contains(searchUrl))
        assertEquals(1, result.newsCount)
        assertEquals(1, result.otherCount)
    }

    @Test
    fun `동적 엔진의 진행 상황이 화면 문구로 전달된다`() = runBlocking {
        val source = object : PageSource {
            override val hasDynamic: Boolean get() = true
            override suspend fun staticFetch(url: String): PageContent =
                PageContent(url, html = "<div id='root'></div><noscript>enable javascript</noscript>")

            override suspend fun dynamicFetch(url: String): PageContent =
                PageContent(url, links = listOf(RawLink("https://n.news.naver.com/mnews/article/1/2", "기사")))

            override suspend fun dynamicFetch(
                url: String,
                targetLinks: Int,
                onProgress: (FetchProgress) -> Unit,
            ): PageContent {
                onProgress(FetchProgress(FetchStage.LOADING))
                onProgress(FetchProgress(FetchStage.RENDERING, foundLinks = 3))
                onProgress(FetchProgress(FetchStage.EXPANDING, foundLinks = 7, round = 1, maxRounds = 5))
                return dynamicFetch(url)
            }
        }
        val messages = mutableListOf<ScrapeProgress>()

        coordinator(source, follow = false).run(
            request = ScrapeRequest(
                TargetKind.NAVER, "", "윤드로저",
                mode = ProcessMode.AUTO, followSearchLinks = false, maxDepth = 1,
            ),
            onProgress = { messages += it },
        )

        assertTrue(messages.any { it.message.contains("찾은 링크 3개") })
        assertTrue(messages.any { it.message.contains("더보기 1/5") && it.collected == 7 })
    }

    @Test
    fun `깊이를 늘리면 그만큼 더 안으로 들어간다`() = runBlocking {
        fun pages() = mapOf(
            "https://example.com/board" to PageContent(
                "https://example.com/board", html = "<a href='/n/1'>자료</a>",
            ),
            "https://example.com/n/1" to PageContent(
                "https://example.com/n/1", html = "<a href='/m/1'>깊은 자료</a>",
            ),
            "https://example.com/m/1" to PageContent(
                "https://example.com/m/1", html = "<a href='/files/deep.pdf'>deep</a>",
            ),
        )

        val two = coordinator(FakeSource(static = pages())).run(
            request = ScrapeRequest(TargetKind.URL, "https://example.com/board", "", mode = ProcessMode.STATIC, maxDepth = 2),
            onProgress = { },
        )
        assertEquals(0, (two as ScrapeOutcome.Success).result.downloadCount)

        val three = coordinator(FakeSource(static = pages())).run(
            request = ScrapeRequest(TargetKind.URL, "https://example.com/board", "", mode = ProcessMode.STATIC, maxDepth = 3),
            onProgress = { },
        )
        assertEquals(1, (three as ScrapeOutcome.Success).result.downloadCount)
    }

    @Test
    fun `네이버 뉴스 검색 결과에서 기사 링크를 모은다`() = runBlocking {
        val searchUrl = NaverSearch.buildUrl("에임드바이오", news = true)
        val source = FakeSource(
            static = mapOf(
                searchUrl to PageContent(
                    finalUrl = searchUrl,
                    title = "에임드바이오 : 네이버 뉴스",
                    html = """
                        <a href="https://n.news.naver.com/mnews/article/001/0012345678">에임드바이오 신약 임상 승인</a>
                        <a href="https://www.hankyung.com/article/2026120212345">에임드바이오 주가 급등</a>
                        <a href="https://www.facebook.com/example">페이스북</a>
                        <a href="https://example.com/notice/1">공지사항</a>
                    """.trimIndent(),
                ),
            ),
        )

        val outcome = coordinator(source, follow = false).run(
            request = ScrapeRequest(
                targetKind = TargetKind.NAVER,
                url = "",
                keyword = "에임드바이오",
                mode = ProcessMode.STATIC,
                followSearchLinks = false,
                maxDepth = 1,
                collectKind = ResultKind.NEWS,
            ),
            onProgress = { },
        )

        val result = (outcome as ScrapeOutcome.Success).result
        assertEquals(2, result.newsCount)
        assertEquals(0, result.downloadCount)
        assertTrue(result.targetLabel.contains("네이버 뉴스 검색"))
        assertEquals(1, source.staticCalls.size)
    }

    @Test
    fun `쉼표 키워드는 그룹마다 검색해 합친다`() = runBlocking {
        val urlA = GoogleSearch.buildUrl("에임드바이오")
        val urlB = GoogleSearch.buildUrl("현대무벡스")
        val source = FakeSource(
            static = mapOf(
                urlA to PageContent(
                    finalUrl = urlA,
                    title = "에임드바이오",
                    html = "<a href='https://news.example.com/a'>에임드바이오 기사</a>",
                ),
                urlB to PageContent(
                    finalUrl = urlB,
                    title = "현대무벡스",
                    html = "<a href='https://news.example.com/b'>현대무벡스 기사</a>",
                ),
            ),
        )

        val outcome = coordinator(source, follow = false).run(
            request = ScrapeRequest(
                targetKind = TargetKind.GOOGLE,
                url = "",
                keyword = "에임드바이오, 현대무벡스",
                mode = ProcessMode.STATIC,
                followSearchLinks = false,
                maxDepth = 1,
            ),
            onProgress = { },
        )

        val result = (outcome as ScrapeOutcome.Success).result
        assertEquals(2, result.links.size)
        assertTrue(source.staticCalls.contains(urlA))
        assertTrue(source.staticCalls.contains(urlB))
    }

    @Test
    fun `사진 링크도 따로 모은다`() = runBlocking {
        val board = "https://example.com/board"
        val source = FakeSource(
            static = mapOf(
                board to PageContent(finalUrl = board, html = "<a href='/n/1'>사진 자료</a>"),
                "https://example.com/n/1" to PageContent(
                    "https://example.com/n/1",
                    html = "<img src='/img/photo.jpg' alt='현장'><img src='/img/logo.png'><a href='/a.pdf'>a</a>",
                ),
            ),
        )
        val outcome = coordinator(source).run(
            request = ScrapeRequest(
                TargetKind.URL, board, "", mode = ProcessMode.STATIC, collectKind = ResultKind.IMAGE,
            ),
            onProgress = { },
        )
        val result = (outcome as ScrapeOutcome.Success).result
        assertEquals(1, result.imageCount)
        assertEquals(0, result.downloadCount)
        assertTrue(result.links.first { it.url.endsWith("/n/1") }.images.first().url.endsWith("photo.jpg"))
    }

    @Test
    fun `같은 주소는 한 번만 방문한다`() = runBlocking {
        val board = "https://example.com/board"
        val source = FakeSource(
            static = mapOf(
                board to PageContent(finalUrl = board, html = "<a href='/n/1'>1</a><a href='/n/2'>2</a>"),
                "https://example.com/n/1" to PageContent(
                    "https://example.com/n/1",
                    html = "<a href='/board'>처음</a><a href='/n/2'>2</a><a href='/n/1'>자신</a><a href='/a.pdf'>a</a>",
                ),
                "https://example.com/n/2" to PageContent(
                    "https://example.com/n/2",
                    html = "<a href='/n/1'>1</a><a href='/b.pdf'>b</a>",
                ),
            ),
        )
        coordinator(source).run(
            request = ScrapeRequest(TargetKind.URL, board, "", mode = ProcessMode.STATIC, maxDepth = 4),
            onProgress = { },
        )
        assertEquals(1, source.staticCalls.count { it == board })
        assertEquals(1, source.staticCalls.count { it == "https://example.com/n/1" })
        assertEquals(1, source.staticCalls.count { it == "https://example.com/n/2" })
    }
}
