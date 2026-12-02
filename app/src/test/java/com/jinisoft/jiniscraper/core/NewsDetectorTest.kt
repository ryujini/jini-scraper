package com.jinisoft.jiniscraper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsDetectorTest {

    @Test
    fun `네이버 뉴스 기사 링크를 알아본다`() {
        assertTrue(NewsDetector.isNewsUrl("https://n.news.naver.com/mnews/article/001/0012345678"))
        assertTrue(NewsDetector.isNewsUrl("https://news.naver.com/main/read.naver?mode=LSD&mid=shm&oid=001&aid=0012345678"))
        assertTrue(NewsDetector.isNewsUrl("https://news.naver.com/mnews/article/421/0001234567?sid=101"))
    }

    @Test
    fun `주요 언론사 기사 링크를 알아본다`() {
        assertTrue(NewsDetector.isNewsUrl("https://www.chosun.com/economy/2026/12/02/ABC123/"))
        assertTrue(NewsDetector.isNewsUrl("https://www.hankyung.com/article/2026120212345"))
        assertTrue(NewsDetector.isNewsUrl("https://www.yna.co.kr/view/AKR20261202000100003"))
        assertTrue(NewsDetector.isNewsUrl("https://www.etnews.com/20261202000123"))
        assertTrue(NewsDetector.isNewsUrl("https://www.mk.co.kr/news/economy/1234567"))
    }

    @Test
    fun `언론사 홈과 일반 페이지는 뉴스 기사가 아니다`() {
        assertFalse(NewsDetector.isNewsUrl("https://www.chosun.com/"))
        assertFalse(NewsDetector.isNewsUrl("https://n.news.naver.com/"))
        assertFalse(NewsDetector.isNewsUrl("https://example.com/notice/1"))
        assertFalse(NewsDetector.isNewsUrl("https://example.com/article.html"))
    }

    @Test
    fun `광고와 스펨 리다이렉트는 뉴스에서 뺀다`() {
        assertFalse(NewsDetector.isNewsUrl("https://adcr.naver.com/adcr?x=1"))
        assertFalse(NewsDetector.isNewsUrl("https://bit.ly/abcd1234"))
        assertFalse(NewsDetector.isNewsUrl("https://doubleclick.net/news/article/1"))
    }

    @Test
    fun `뉴스 링크를 기사로 모은다`() {
        val links = listOf(
            RawLink("https://n.news.naver.com/mnews/article/001/0012345678", "에임드바이오, 신약 임상 승인"),
            RawLink("https://n.news.naver.com/mnews/article/001/0012345678", "중복"),
            RawLink("https://www.hankyung.com/article/2026120212345", "에임드바이오 주가 급등"),
            RawLink("https://example.com/notice/1", "공지"),
            RawLink("https://adcr.naver.com/adcr?x=1", "광고"),
        )
        val found = NewsDetector.extract(links, "https://search.naver.com", limit = 10)
        assertEquals(2, found.size)
        assertTrue(found.all { it.kind == LinkKind.NEWS })
        assertEquals("에임드바이오, 신약 임상 승인", found[0].label)
    }
}
