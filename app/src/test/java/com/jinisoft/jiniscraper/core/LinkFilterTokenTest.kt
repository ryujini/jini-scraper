package com.jinisoft.jiniscraper.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkFilterTokenTest {

    @Test
    fun `ad 글자가 들어 있을 뿐인 정상 주소는 통과시킨다`() {
        assertFalse(LinkFilter.isAdOrTracking("https://example.com/download/report.pdf"))
        assertFalse(LinkFilter.isAdOrTracking("https://example.com/files/adapter-guide.pdf"))
        assertFalse(LinkFilter.isAdOrTracking("https://example.com/blog/shadow-boxing"))
        assertFalse(LinkFilter.isAdOrTracking("https://example.com/css/gradient.css"))
        assertFalse(LinkFilter.isAdOrTracking("https://example.com/roadmap/2026"))
        assertFalse(LinkFilter.isAdOrTracking("https://adobe.com/stock"))
        assertFalse(LinkFilter.isAdOrTracking("https://example.com/board/view?id=1"))
    }

    @Test
    fun `단어 단위로 광고 경로와 호스트를 거른다`() {
        assertTrue(LinkFilter.isAdOrTracking("https://ads.example.com/banner"))
        assertTrue(LinkFilter.isAdOrTracking("https://example.com/ad/1234"))
        assertTrue(LinkFilter.isAdOrTracking("https://example.com/ads/1234"))
        assertTrue(LinkFilter.isAdOrTracking("https://example.com/sponsored/post"))
        assertTrue(LinkFilter.isAdOrTracking("https://example.com/promoted/1"))
        assertTrue(LinkFilter.isAdOrTracking("https://affiliate.example.com/go"))
    }

    @Test
    fun `네이버다음 광고 서버도 거른다`() {
        assertTrue(LinkFilter.isAdOrTracking("https://adcr.naver.com/adcr?x=1"))
        assertTrue(LinkFilter.isAdOrTracking("https://display.ad.daum.net/ads?x=1"))
    }

    @Test
    fun `추적 파라미터가 붙은 링크는 거른다`() {
        assertTrue(LinkFilter.isAdOrTracking("https://example.com/out?aff_id=77"))
        assertTrue(LinkFilter.isAdOrTracking("https://example.com/out?tracking_id=abc"))
        assertTrue(LinkFilter.isAdOrTracking("https://example.com/page?gclid=abc"))
    }

    @Test
    fun `utm 파라미터만 붙은 글 주소는 내용 링크로 본다`() {
        assertFalse(LinkFilter.isAdOrTracking("https://blog.example.com/post?utm_source=naver"))
    }

    @Test
    fun `광고 상자 안의 링크는 주소가 멀쩡해도 건너뛴다`() {
        val inAd = RawLink("https://example.com/notice/1", "공지", adContext = true)
        assertTrue(LinkFilter.shouldSkip(inAd))
        val normal = RawLink("https://example.com/notice/1", "공지")
        assertFalse(LinkFilter.shouldSkip(normal))
    }
}
