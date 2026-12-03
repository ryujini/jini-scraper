package com.jinisoft.jiniscraper.fichier

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 목록 페이지의 '다음 페이지' 찾기. */
class PaginationTest {

    @Test
    fun `wp-pagenavi 의 다음 페이지 링크를 찾는다`() {
        val html = """
            <div class="phantrang"><div class="wp-pagenavi">
              <a class="page smaller" href="https://dlpsgame.com/?s=God+of+war">1</a>
              <span class="current">2</span>
              <a class="page larger" href="https://dlpsgame.com/page/3/?s=God+of+war">3</a>
              <a class="nextpostslink" rel="next" href="https://dlpsgame.com/page/3/?s=God+of+war">»</a>
            </div></div>
        """.trimIndent()

        assertEquals(
            "https://dlpsgame.com/page/3/?s=God+of+war",
            Pagination.nextUrl(html, "https://dlpsgame.com/page/2/?s=God+of+war"),
        )
    }

    @Test
    fun `next page-numbers 와 상대 주소도 따라간다`() {
        val html = """<nav><a class="next page-numbers" href="/page/4/?s=God+of+war">다음</a></nav>"""
        assertEquals(
            "https://dlpsgame.com/page/4/?s=God+of+war",
            Pagination.nextUrl(html, "https://dlpsgame.com/page/3/?s=God+of+war"),
        )
    }

    @Test
    fun `link rel=next 만 있어도 찾는다`() {
        val html = """<html><head><link rel="next" href="https://dlpsgame.com/page/2/"></head></html>"""
        assertEquals(
            "https://dlpsgame.com/page/2/",
            Pagination.nextUrl(html, "https://dlpsgame.com/"),
        )
    }

    @Test
    fun `다음 페이지가 없으면 null`() {
        val html = """<div class="wp-pagenavi"><span class="current">3</span><a class="page" href="/page/2/">2</a></div>"""
        assertNull(Pagination.nextUrl(html, "https://dlpsgame.com/page/3/"))
        assertNull(Pagination.nextUrl(null, "https://dlpsgame.com/page/3/"))
    }

    @Test
    fun `자기 자신을 가리키는 다음 링크는 다음 페이지로 치지 않는다`() {
        val html = """<a class="nextpostslink" rel="next" href="https://dlpsgame.com/page/3/">»</a>"""
        assertNull(Pagination.nextUrl(html, "https://dlpsgame.com/page/3/"))
    }

    @Test
    fun `주소 열쇠는 끝 슬래시와 대소문자 차이를 없앤다`() {
        assertEquals(Pagination.key("https://DLPSGame.com/page/2/"), Pagination.key("https://dlpsgame.com/page/2"))
        assertFalse(Pagination.key("https://dlpsgame.com/page/2/") == Pagination.key("https://dlpsgame.com/page/3/"))
        assertTrue(Pagination.key("https://dlpsgame.com/page/2/#top") == Pagination.key("https://dlpsgame.com/page/2/"))
    }
}
