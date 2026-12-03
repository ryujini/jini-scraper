package com.jinisoft.jiniscraper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicPageParserTest {

    @Test
    fun `웹뷰 JSON 을 페이지 내용으로 바꾼다`() {
        val json = """
            {"url":"https://example.com/board","title":"자료실","text":"목록",
             "links":[{"u":"https://example.com/a.pdf","t":"보고서","d":true},
                      {"u":"https://example.com/b","t":"글","d":false}]}
        """.trimIndent()
        val page = DynamicPageParser.parse(json)
        assertEquals("https://example.com/board", page.finalUrl)
        assertEquals("자료실", page.title)
        assertEquals(2, page.linksOrParse().size)
        assertTrue(page.linksOrParse().first().downloadAttr)
    }

    @Test
    fun `빈 값과 깨진 JSON 은 빈 페이지`() {
        assertTrue(DynamicPageParser.parse("").linksOrParse().isEmpty())
        assertTrue(DynamicPageParser.parse("{not json}").linksOrParse().isEmpty())
    }

    @Test
    fun `링크 배열이 없어도 읽는다`() {
        val page = DynamicPageParser.parse("""{"url":"https://example.com","title":"t","text":"x"}""")
        assertEquals("https://example.com", page.finalUrl)
        assertTrue(page.linksOrParse().isEmpty())
    }

    @Test
    fun `본문 메타 사진 동영상 파일 검색카드 정보를 함께 읽는다`() {
        val json = """
            {"url":"https://example.com/news/1","title":"뉴스","text":"요약",
             "description":"설명","content":"본문","author":"기자","publishedAt":"2026-12-01",
             "canonical":"https://example.com/news/1",
             "headings":["제목","소제목"],
             "images":["https://example.com/a.jpg"],
             "videos":["https://example.com/v.mp4"],
             "files":["https://example.com/a.pdf"],
             "snippets":{"https://example.com/b":"카드 설명"},
             "sources":{"https://example.com/b":"example.com"},
             "links":[{"u":"https://example.com/b","t":"결과","a":true}]}
        """.trimIndent()
        val page = DynamicPageParser.parse(json)
        assertEquals("설명", page.description)
        assertEquals("본문", page.content)
        assertEquals("기자", page.author)
        assertEquals("2026-12-01", page.publishedAt)
        assertEquals(listOf("제목", "소제목"), page.headings)
        assertEquals(listOf("https://example.com/a.jpg"), page.images)
        assertEquals(listOf("https://example.com/v.mp4"), page.videos)
        assertEquals(listOf("https://example.com/a.pdf"), page.files)
        assertEquals("카드 설명", page.serpSnippets["https://example.com/b"])
        assertEquals("example.com", page.serpSources["https://example.com/b"])
        assertTrue(page.linksOrParse().first().adContext)
    }
}
