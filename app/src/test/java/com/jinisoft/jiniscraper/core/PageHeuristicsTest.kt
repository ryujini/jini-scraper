package com.jinisoft.jiniscraper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageHeuristicsTest {

    @Test
    fun `캡차 문구를 알아본다`() {
        val page = PageContent(
            finalUrl = "https://www.google.com/search?q=x",
            title = "Before you continue",
            textSample = "우리는 로봇이 아닙니다",
        )
        assertEquals("봇 확인(캡차) 화면이 떴습니다", PageHeuristics.blockReason(page))
    }

    @Test
    fun `구글 sorry 화면을 알아본다`() {
        val page = PageContent(
            finalUrl = "https://www.google.com/sorry/index?continue=x",
            title = "Sorry",
            textSample = "우리의 시스템이 자동화된 쿼리를 감지했습니다",
        )
        assertEquals("구글이 자동화된 요청으로 판단했습니다", PageHeuristics.blockReason(page))
    }

    @Test
    fun `Cloudflare 확인 화면을 알아본다`() {
        val page = PageContent(
            finalUrl = "https://example.com/board",
            title = "Just a moment...",
            textSample = "Checking your browser before accessing the site",
        )
        assertEquals("Cloudflare 보안 확인 화면이 떴습니다", PageHeuristics.blockReason(page))
    }

    @Test
    fun `403 과 429 를 차단으로 본다`() {
        assertEquals(
            "사이트가 접속을 막았습니다 (HTTP 403)",
            PageHeuristics.blockReason(PageContent("https://example.com", statusCode = 403)),
        )
        assertEquals(
            "요청이 너무 많습니다 (HTTP 429)",
            PageHeuristics.blockReason(PageContent("https://example.com", statusCode = 429)),
        )
    }

    @Test
    fun `정상 페이지는 통과`() {
        val page = PageContent(
            finalUrl = "https://example.com/board",
            title = "자료실",
            html = "<html><body><a href='/a'>a</a><a href='/b'>b</a><a href='/c'>c</a>" +
                "<a href='/d'>d</a><a href='/e'>e</a></body></html>",
            textSample = "자료 목록입니다",
        )
        assertNull(PageHeuristics.blockReason(page))
    }

    @Test
    fun `링크가 거의 없는 페이지는 스크립트 렌더링으로 본다`() {
        val page = PageContent(
            finalUrl = "https://example.com/app",
            title = "앱",
            html = "<html><body><div id='root'></div><noscript>JavaScript is required</noscript></body></html>",
        )
        assertTrue(PageHeuristics.isLikelyScriptRendered(page, 0))
        assertFalse(PageHeuristics.isLikelyScriptRendered(page, 12))
    }

    @Test
    fun `검색엔진 잡음 링크를 거른다`() {
        assertTrue(NoiseFilter.isNoise("https://www.google.com/search?q=x"))
        assertTrue(NoiseFilter.isNoise("https://accounts.google.com/signin"))
        assertTrue(NoiseFilter.isNoise("https://example.com/style.css"))
        assertFalse(NoiseFilter.isNoise("https://example.com/board/1"))
    }
}
