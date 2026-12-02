package com.jinisoft.jiniscraper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkRankerTest {

    @Test
    fun `키워드가 걸린 링크를 앞으로 당긴다`() {
        val links = listOf(
            RawLink("https://example.com/board/2", "날씨 이야기"),
            RawLink("https://example.com/board/1", "2026 예산 자료"),
            RawLink("https://example.com/board/3", "잡담"),
        )
        val ranked = LinkRanker.rank(links, "예산")
        assertEquals("2026 예산 자료", ranked.first().text)
    }

    @Test
    fun `다음 페이지 링크를 알아본다`() {
        assertTrue(LinkRanker.isPagination("다음", "https://example.com/board?page=2"))
        assertTrue(LinkRanker.isPagination("next", "https://example.com/list"))
        assertTrue(LinkRanker.isPagination("2", "https://example.com/board?p=2"))
        assertFalse(LinkRanker.isPagination("공지사항", "https://example.com/notice/1"))
    }

    @Test
    fun `다음 페이지가 키워드 링크 다음 순서로 온다`() {
        val links = listOf(
            RawLink("https://example.com/board/1", "예산 자료"),
            RawLink("https://example.com/board?page=2", "다음"),
            RawLink("https://example.com/board/2", "기타"),
        )
        val ranked = LinkRanker.rank(links, "예산")
        assertEquals("예산 자료", ranked[0].text)
        assertEquals("다음", ranked[1].text)
    }

    @Test
    fun `SNS 와 로그인 링크는 뺀다`() {
        assertTrue(LinkRanker.isExcluded("https://www.facebook.com/example"))
        assertTrue(LinkRanker.isExcluded("https://x.com/example"))
        assertTrue(LinkRanker.isExcluded("https://example.com/login?next=/board"))
        assertTrue(LinkRanker.isExcluded("https://example.com/member/join"))
        assertFalse(LinkRanker.isExcluded("https://example.com/board/1"))
    }

    @Test
    fun `키워드가 없으면 원래 순서를 지킨다`() {
        val links = listOf(
            RawLink("https://example.com/a", "첫째"),
            RawLink("https://example.com/b", "둘째"),
        )
        assertEquals(listOf("첫째", "둘째"), LinkRanker.rank(links, "").map { it.text })
    }
}
