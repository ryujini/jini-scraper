package com.jinisoft.jiniscraper.fichier

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 목록(검색 결과) 페이지에서 글 제목 + 상세 주소 뽑기. */
class ListPageParserTest {

    private val base = "https://dlpsgame.com/?s=God+of+war"

    private val html = """
        <html><body>
        <div class='widget HTML'><h3>
          <a href="https://dlpsgame.com/list-all-game-ps2/">List Game PS2</a>
          <a href="https://dlpsgame.com/list-all-game-ps5/">List Game PS5</a>
        </h3></div>
        <div class="blog-posts hfeed">
          <div class="post bar hentry">
            <h2 class="post-title entry-title">
              <a href="https://dlpsgame.com/god-of-war-sons-of-sparta-ps4-pkg/">God of War Sons of Sparta</a>
            </h2>
            <div class="post-body entry-content"><a href="https://dlpsgame.com/god-of-war-sons-of-sparta-ps4-pkg/"><img src="x.jpg"></a></div>
          </div>
          <div class="post bar hentry">
            <h2 class="post-title entry-title">
              <a href="https://dlpsgame.com/god-of-war-ragnarok-ps5/">God Of War Ragnarok</a>
            </h2>
          </div>
          <div class="post bar hentry">
            <h2 class="post-title entry-title">
              <a href="https://dlpsgame.com/god-of-war-ragnarok-ps5/">God Of War Ragnarok</a>
            </h2>
          </div>
        </div>
        <a class="page larger" href="https://dlpsgame.com/page/2/?s=God+of+war">Page 2</a>
        <a href="https://dlpsgame.com/category/simulation/">Simulation</a>
        </body></html>
    """.trimIndent()

    @Test
    fun `글 제목과 상세 주소를 뽑는다`() {
        val entries = ListPageParser.parse(html, base)
        assertEquals(2, entries.size)
        assertEquals("God of War Sons of Sparta", entries[0].title)
        assertEquals("https://dlpsgame.com/god-of-war-sons-of-sparta-ps4-pkg/", entries[0].url)
        assertEquals("God Of War Ragnarok", entries[1].title)
    }

    @Test
    fun `분류·페이지 넘김·목록 링크는 글 링크가 아니다`() {
        val urls = ListPageParser.parse(html, base).map { it.url }
        assertTrue(urls.none { it.contains("/category/") })
        assertTrue(urls.none { it.contains("/page/") })
        assertTrue(urls.none { it.contains("/list-all-game") })
    }

    @Test
    fun `동적 엔진의 링크 목록에서도 뽑는다`() {
        val links = listOf(
            com.jinisoft.jiniscraper.core.RawLink("https://dlpsgame.com/god-of-war-ps4-pkg/", "God of War"),
            com.jinisoft.jiniscraper.core.RawLink("https://dlpsgame.com/category/ps4/", "PS4"),
            com.jinisoft.jiniscraper.core.RawLink("https://dlpsgame.com/god-of-war-2018-ps4-pkg/", "God of War 2018"),
        )
        val entries = ListPageParser.parseLinks(links, base)
        assertEquals(2, entries.size)
        assertEquals("God of War", entries[0].title)
    }

    @Test
    fun `개수 상한을 지킨다`() {
        assertEquals(1, ListPageParser.parse(html, base, limit = 1).size)
    }
}
