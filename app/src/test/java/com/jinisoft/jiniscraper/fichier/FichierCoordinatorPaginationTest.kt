package com.jinisoft.jiniscraper.fichier

import com.jinisoft.jiniscraper.core.PageContent
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 목록 페이지를 넘겨 가며 건수만큼(또는 끝까지) 상세 페이지를 확인하는지.
 *
 * 이 사이트는 한 목록 페이지에 글 20개, 다음 장은 `/page/2/?s=…` 입니다.
 */
class FichierCoordinatorPaginationTest {

    private val base = "https://dlpsgame.com/"
    private val searchUrl = "https://dlpsgame.com/?s=God+of+war"
    private fun pageUrl(number: Int) = "https://dlpsgame.com/page/$number/?s=God+of+war"
    private fun detailUrl(page: Int, index: Int) = "https://dlpsgame.com/game-$page-$index/"

    private fun listHtml(page: Int, next: String?): String {
        val posts = (1..20).joinToString("\n") { index ->
            """
            <div class="post">
              <h2 class="post-title entry-title"><a href="${detailUrl(page, index)}">Game $page-$index</a></h2>
            </div>
            """.trimIndent()
        }
        val nextLink = next?.let {
            """<a class="nextpostslink" rel="next" href="$it">»</a>"""
        }.orEmpty()
        return """<html><body>$posts<div class="wp-pagenavi">$nextLink</div></body></html>"""
    }

    private fun detailHtml(page: Int, index: Int): String = """
        <html><body><div class="post-body">
          <p>CUSA57767 – USA</p>
          <p>Game + Update 1.01 (7.00+) : <a href="https://1fichier.com/?file${page}${index.toString().padStart(3, '0')}x">1File</a></p>
          <p>Voice : English, Korean</p>
        </div></body></html>
    """.trimIndent()

    private class FakeSource(private val pages: Map<String, PageContent>) : FichierPageSource {
        override val hasDynamic: Boolean get() = true
        val requests = mutableListOf<String>()

        override suspend fun fetch(url: String, prefer: FichierFetch, referer: String?): PageContent {
            requests += url
            return pages[url] ?: throw IllegalStateException("페이지 없음: $url")
        }

        fun listRequests() = requests.filter { it.contains("dlpsgame.com") && !it.contains("/game-") }
        fun detailRequests() = requests.filter { it.contains("/game-") }
    }

    /** 3페이지까지 있는 사이트(마지막 페이지에는 다음 링크 없음). */
    private fun site(lastPageNext: String? = null): FakeSource {
        val pages = LinkedHashMap<String, PageContent>()
        pages[searchUrl] = PageContent(finalUrl = searchUrl, html = listHtml(1, pageUrl(2)))
        pages[pageUrl(2)] = PageContent(finalUrl = pageUrl(2), html = listHtml(2, pageUrl(3)))
        pages[pageUrl(3)] = PageContent(finalUrl = pageUrl(3), html = listHtml(3, lastPageNext))
        for (page in 1..3) {
            for (index in 1..20) {
                val url = detailUrl(page, index)
                pages[url] = PageContent(finalUrl = url, html = detailHtml(page, index))
            }
        }
        return FakeSource(pages)
    }

    private fun coordinator(source: FichierPageSource) = FichierCoordinator(
        source = source,
        clock = { 1L },
        sleeper = { },
        delayPicker = { 0L },
    )

    @Test
    fun `건수가 있으면 첫 페이지 20개 뒤 다음 페이지에서 10개만 채우고 멈춘다`() = runBlocking {
        val fake = site()
        val result = coordinator(fake).run(FichierRequest(base, "God of war", maxItems = 30)) { _, _ -> }

        assertFalse(result.failed)
        assertEquals(30, result.items.size)
        assertEquals(30, fake.detailRequests().size)
        assertTrue(fake.listRequests().contains(pageUrl(2)))
        assertFalse(fake.listRequests().contains(pageUrl(3)))
        assertEquals(detailUrl(1, 1), result.items.first().detailUrl)
        assertEquals(detailUrl(2, 10), result.items.last().detailUrl)
        assertTrue(result.items.all { it.status == ItemStatus.DONE })
        assertTrue(result.items.all { it.groups().single().title == "CUSA57767 – USA" })
    }

    @Test
    fun `건수를 첫 페이지 안에서 채우면 다음 페이지를 열지 않는다`() = runBlocking {
        val fake = site()
        val result = coordinator(fake).run(FichierRequest(base, "God of war", maxItems = 8)) { _, _ -> }

        assertEquals(8, result.items.size)
        assertEquals(8, fake.detailRequests().size)
        assertEquals(listOf(searchUrl), fake.listRequests())
    }

    @Test
    fun `건수를 비우면 다음 페이지가 없을 때까지 끝까지 이어 간다`() = runBlocking {
        val fake = site()
        val result = coordinator(fake).run(FichierRequest(base, "God of war", maxItems = null)) { _, _ -> }

        assertEquals(60, result.items.size)
        assertEquals(60, fake.detailRequests().size)
        assertEquals(listOf(searchUrl, pageUrl(2), pageUrl(3)), fake.listRequests())
        assertTrue(result.items.all { it.status == ItemStatus.DONE })
    }

    @Test
    fun `다음 페이지가 자기 자신이나 앞 페이지를 가리켜도 같은 페이지를 다시 열지 않는다`() = runBlocking {
        val fake = site(lastPageNext = searchUrl)
        val result = coordinator(fake).run(FichierRequest(base, "God of war", maxItems = null)) { _, _ -> }

        assertEquals(60, result.items.size)
        assertEquals(3, fake.listRequests().size)
    }

    @Test
    fun `페이지를 넘길 때 진행 상황에 페이지 번호가 실린다`() = runBlocking {
        val fake = site()
        val pages = mutableListOf<Int>()
        coordinator(fake).run(FichierRequest(base, "God of war", maxItems = 30)) { _, progress ->
            if (progress.page > 0) pages += progress.page
        }

        assertTrue(pages.contains(1))
        assertTrue(pages.contains(2))
    }
}
