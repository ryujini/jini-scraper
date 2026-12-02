package com.jinisoft.jiniscraper.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkFilterTest {

    @Test
    fun `알려진 광고 도메인을 거른다`() {
        assertTrue(LinkFilter.isAdOrTracking("https://doubleclick.net/ad/123"))
        assertTrue(LinkFilter.isAdOrTracking("https://ad.doubleclick.net/ddm/track"))
        assertTrue(LinkFilter.isAdOrTracking("https://www.googlesyndication.com/pagead/js/adsbygoogle.js"))
        assertTrue(LinkFilter.isAdOrTracking("https://pagead2.googlesyndication.com/pagead/show_ads.js"))
        assertTrue(LinkFilter.isAdOrTracking("https://www.googleadservices.com/pagead/aclk?sa=L"))
        assertTrue(LinkFilter.isAdOrTracking("https://adservice.google.co.kr/adsid/integrator.js"))
        assertTrue(LinkFilter.isAdOrTracking("https://cdn.taboola.com/libtrc/x"))
        assertTrue(LinkFilter.isAdOrTracking("https://outbrain.com/outbrain.js"))
        assertTrue(LinkFilter.isAdOrTracking("https://static.criteo.net/js/ld.js"))
        assertTrue(LinkFilter.isAdOrTracking("https://ib.adnxs.com/seg?add=1"))
        assertTrue(LinkFilter.isAdOrTracking("https://popads.net/x"))
        assertTrue(LinkFilter.isAdOrTracking("https://www.propellerads.com/x"))
    }

    @Test
    fun `광고 경로와 파라미터를 거른다`() {
        assertTrue(LinkFilter.isAdOrTracking("https://example.com/pagead/js/adsbygoogle.js"))
        assertTrue(LinkFilter.isAdOrTracking("https://example.com/aclk?sa=L&ai=xyz"))
        assertTrue(LinkFilter.isAdOrTracking("https://example.com/adclick?url=x"))
        assertTrue(LinkFilter.isAdOrTracking("https://example.com/ads/banner.png"))
        assertTrue(LinkFilter.isAdOrTracking("https://example.com/redirect?adurl=https://x.com"))
    }

    @Test
    fun `정상 링크는 통과시킨다`() {
        assertFalse(LinkFilter.isAdOrTracking("https://example.com/notice/123"))
        assertFalse(LinkFilter.isAdOrTracking("https://example.com/files/report.pdf"))
        assertFalse(LinkFilter.isAdOrTracking("https://www.google.com/search?q=test"))
        assertFalse(LinkFilter.isAdOrTracking("https://blog.example.co.kr/post?utm_source=naver"))
    }

    @Test
    fun `RawLink 판정은 풀어 본 주소로 한다`() {
        val wrapped = RawLink("https://www.googleadservices.com/pagead/aclk?adurl=https%3A%2F%2Fexample.com")
        assertTrue(LinkFilter.shouldSkip(wrapped))
        val normal = RawLink("https://example.com/file.zip")
        assertFalse(LinkFilter.shouldSkip(normal))
    }
}
