package com.jinisoft.jiniscraper.core

import com.jinisoft.jiniscraper.data.ScrapeSettingsSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleSearchAndSettingsTest {

    @Test
    fun `검색 주소에 키워드가 인코딩된다`() {
        val url = GoogleSearch.buildUrl("2026 예산 보고서")
        assertTrue(url.startsWith("https://www.google.com/search?q="))
        assertTrue(url.contains("num=20"))
        assertTrue(url.contains("hl=ko"))
        assertTrue(url.contains("q=2026%20"))
        // 공백은 '+' 가 아니라 %20 으로 들어갑니다.
        assertTrue(!url.substringAfter("q=").substringBefore("&").contains("+"))
    }

    @Test
    fun `다음 페이지 주소`() {
        val url = GoogleSearch.buildUrl("예산", page = 2)
        assertTrue(url.contains("start=20"))
    }

    @Test
    fun `검색 라벨`() {
        assertEquals("Google 검색 · 예산", GoogleSearch.label(" 예산 "))
    }

    @Test
    fun `설정의 링크 수는 허용 값만 쓴다`() {
        assertEquals(20, ScrapeSettingsSpec.normalizeMaxLinks(25))
        assertEquals(30, ScrapeSettingsSpec.normalizeMaxLinks(30))
        assertEquals(20, ScrapeSettingsSpec.normalizeMaxLinks(-1))
        assertTrue(ScrapeSettingsSpec.MAX_LINK_OPTIONS.contains(50))
    }
}
