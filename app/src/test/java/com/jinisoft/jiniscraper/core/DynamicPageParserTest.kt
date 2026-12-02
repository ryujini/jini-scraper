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
}
