package com.jinisoft.jiniscraper.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleSerpFilterTest {

    @Test
    fun `검색 결과로 뜬 SNS 뉴스 유튜브 외부 사이트는 남긴다`() {
        assertFalse(GoogleSerpFilter.isSerpNoise("https://www.instagram.com/p/abc123"))
        assertFalse(GoogleSerpFilter.isSerpNoise("https://x.com/someone/status/123"))
        assertFalse(GoogleSerpFilter.isSerpNoise("https://www.facebook.com/somepage"))
        assertFalse(GoogleSerpFilter.isSerpNoise("https://www.linkedin.com/in/someone"))
        assertFalse(GoogleSerpFilter.isSerpNoise("https://www.hankyung.com/article/2026120212345"))
        assertFalse(GoogleSerpFilter.isSerpNoise("https://www.youtube.com/watch?v=abc123"))
        assertFalse(GoogleSerpFilter.isSerpNoise("https://www.example.com/board/1"))
    }

    @Test
    fun `유용한 구글 결과 카드는 남긴다`() {
        assertFalse(GoogleSerpFilter.isSerpNoise("https://www.google.com/finance/quote/005930:KRX"))
        assertFalse(GoogleSerpFilter.isSerpNoise("https://www.google.com/maps/place/Seoul"))
        assertFalse(GoogleSerpFilter.isSerpNoise("https://maps.google.com/maps?q=Seoul"))
        assertFalse(GoogleSerpFilter.isSerpNoise("https://play.google.com/store/apps/details?id=com.example"))
        assertFalse(GoogleSerpFilter.isSerpNoise("https://news.google.com/articles/abc"))
        assertFalse(GoogleSerpFilter.isSerpNoise("https://www.google.com/travel/hotels"))
    }

    @Test
    fun `순수 구글 내비게이션 계정 정책 링크는 뺀다`() {
        assertTrue(GoogleSerpFilter.isSerpNoise("https://accounts.google.com/ServiceLogin"))
        assertTrue(GoogleSerpFilter.isSerpNoise("https://policies.google.com/privacy"))
        assertTrue(GoogleSerpFilter.isSerpNoise("https://support.google.com/websearch"))
        assertTrue(GoogleSerpFilter.isSerpNoise("https://www.google.com/search?q=예산&start=10"))
        assertTrue(GoogleSerpFilter.isSerpNoise("https://www.google.com/search?q=예산&tbm=isch"))
        assertTrue(GoogleSerpFilter.isSerpNoise("https://www.google.com/preferences"))
        assertTrue(GoogleSerpFilter.isSerpNoise("https://www.google.com/setprefs?sig=1"))
        assertTrue(GoogleSerpFilter.isSerpNoise("https://www.google.com/url?q=&sa=t"))
        assertTrue(GoogleSerpFilter.isSerpNoise("https://www.google.com/advanced_search"))
        assertTrue(GoogleSerpFilter.isSerpNoise("https://www.google.co.kr/"))
        assertTrue(GoogleSerpFilter.isSerpNoise("https://myaccount.google.com/"))
    }

    @Test
    fun `광고 서버와 정적 파일은 뺀다`() {
        assertTrue(GoogleSerpFilter.isSerpNoise("https://www.gstatic.com/images/branding/x.png"))
        assertTrue(GoogleSerpFilter.isSerpNoise("https://ssl.gstatic.com/gb/images/i1.png"))
        assertTrue(GoogleSerpFilter.isSerpNoise("https://adservice.google.com/adsid/integrator.js"))
    }

    @Test
    fun `구글 계열 호스트를 알아본다`() {
        assertTrue(GoogleSerpFilter.isGoogleFamily("www.google.com"))
        assertTrue(GoogleSerpFilter.isGoogleFamily("google.co.kr"))
        assertTrue(GoogleSerpFilter.isGoogleFamily("www.google.co.kr"))
        assertTrue(GoogleSerpFilter.isGoogleFamily("maps.google.com"))
        assertFalse(GoogleSerpFilter.isGoogleFamily("notgoogle.com"))
        assertFalse(GoogleSerpFilter.isGoogleFamily("example.com"))
    }
}
